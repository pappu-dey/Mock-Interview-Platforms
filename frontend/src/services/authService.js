import { API_BASE_URL } from '../config/apiConfig.js'

const KEYS = {
  TOKEN: 'jwt_token',
  ROLE: 'user_role',
  EMAIL: 'user_email',
  NAME: 'user_name',
}

const unavailable = 'This service is unavailable. Please try again later.'

async function post(path, body, account = false) {
  const headers = { 'Content-Type': 'application/json' }
  if (account) {
    const token = getCurrentUser().token
    if (!token) throw new Error('Please sign in again.')
    headers.Authorization = 'Bearer ' + token
  }
  const base = account ? '/api/account/email-verification/' : '/api/auth/'
  const request = account ? sessionFetch : fetch
  const response = await request(API_BASE_URL + base + path, {
    method: 'POST', headers, body: JSON.stringify(body),
  })
  const { status } = response
  if (status === 429) {
    const retry = response.headers.get('Retry-After')
    const seconds = Number(retry) || Math.ceil((Date.parse(retry) - Date.now()) / 1000)
    throw Object.assign(new Error('Too many attempts. Please wait before trying again.'), {
      retryAfter: seconds > 0 ? seconds : 60,
    })
  }
  if (!response.ok) {
    if (status === 403) throw new Error('Access denied. Please check your permissions.')
    if (account && status === 401) throw new Error('Please sign in again.')
    if (path === 'reset-password' && [400, 401].includes(status)) {
      throw Object.assign(new Error('Invalid or expired reset token. Request a new code.'), { restart: true })
    }
    if (path === 'register') throw new Error('Could not create account. Check the code or request a new one.')
    if (status === 400 && path.startsWith('send-')) throw new Error('Check your email address and try again.')
    if (status >= 500 || [404, 405].includes(status)) throw new Error(unavailable)
    if (path === 'login') throw new Error('Sign-in failed. Check your email and password.')
    if (path.startsWith('verify')) throw new Error('Invalid or expired OTP. Try again or request another code.')
    if (path === 'reset-password') throw new Error('Reset failed. Request a new code and try again.')
    throw new Error('Unable to complete this request. Please try again later.')
  }
  const data = await response.json().catch(() => null)
  if (!data || data.error || data.success === false) throw new Error(unavailable)
  return data
}

function saveSession({ token, role, email, fullName }) {
  localStorage.setItem(KEYS.TOKEN, token)
  localStorage.setItem(KEYS.ROLE, role || '')
  localStorage.setItem(KEYS.EMAIL, email || '')
  if (fullName) {
    localStorage.setItem(KEYS.NAME, fullName)
  } else {
    localStorage.removeItem(KEYS.NAME)
  }
}

/**
 * Remove all auth-related keys from localStorage.
 */
function clearSession() {
  Object.values(KEYS).forEach((k) => localStorage.removeItem(k))
}

// Decode expiry for UI timing only. Spring validates the signature and permissions.
function expiresAt(token) {
  try {
    const parts = token.split('.')
    if (parts.length !== 3 || !parts.every(Boolean)) return 0
    const payload = JSON.parse(atob(parts[1].replaceAll('-', '+').replaceAll('_', '/')))
    return Number.isFinite(payload.exp) ? payload.exp * 1000 : 0
  } catch {
    return 0
  }
}

function isAuthenticated() {
  const token = localStorage.getItem(KEYS.TOKEN)
  if (expiresAt(token) > Date.now()) return true
  clearSession()
  return false
}

function expireSession(token) {
  if (!token || token !== localStorage.getItem(KEYS.TOKEN)) return
  clearSession()
  if (typeof window !== 'undefined') window.location.replace('/login')
}

export async function sessionFetch(url, options) {
  const token = localStorage.getItem(KEYS.TOKEN)
  const response = await fetch(url, options)
  // Spring can reject an unauthenticated request with 403. A role denial
  // on an admin resource alone is not a reason to discard a valid session.
  if (response.status === 401 || (response.status === 403 &&
      /\/api\/(account|dashboard|profile|resume|performance|practice)(?:[/?]|$)/.test(url))) {
    expireSession(token)
  }
  return response
}

/**
 * Returns true ONLY for users with the ADMIN role.
 */
function isAdmin() {
  const role = localStorage.getItem(KEYS.ROLE)
  if (!role) return false
  const normalized = role.trim().toUpperCase()
  return normalized === 'ADMIN' || normalized === 'ROLE_ADMIN'
}

/**
 * Returns the current user's stored credentials.
 * @returns {{ email: string|null, role: string|null, token: string|null, fullName: string|null }}
 */
function getCurrentUser() {
  return {
    email: localStorage.getItem(KEYS.EMAIL),
    role: localStorage.getItem(KEYS.ROLE),
    token: localStorage.getItem(KEYS.TOKEN),
    fullName: localStorage.getItem(KEYS.NAME),
  }
}

function requireValue(value) {
  if (typeof value !== 'string' || !value.trim()) throw new Error(unavailable)
  return value
}

function startSession(data, email) {
  if (expiresAt(data.token) <= Date.now()) throw new Error(unavailable)
  requireValue(data.message)
  if (typeof data.fullName !== 'string') throw new Error(unavailable)
  if (typeof data.role !== 'string' || !/^(ROLE_)?(STUDENT|ADMIN|COMPANY)$/i.test(data.role)) throw new Error(unavailable)
  localStorage.removeItem('mock_practice_state')
  saveSession({ ...data, email })
  return { ...data, email }
}

async function sendOtp(purpose, email) {
  const data = purpose === 'account'
    ? await post('send', undefined, true)
    : await post('send-' + purpose + '-otp', { email })
  requireValue(data.message)
  return { message: data.message, verified: purpose === 'account' && data.message === 'Email already verified' }
}

async function verifyOtp(purpose, email, otp) {
  if (purpose === 'account') {
    const data = await post('verify', { otp }, true)
    if (data.message !== 'Email verified successfully') throw new Error(unavailable)
    return
  }
  if (!['login', 'reset'].includes(purpose)) throw new Error('Invalid verification purpose.')
  const data = await post('verify-' + purpose + '-otp', { email, otp })
  if (purpose === 'login') return startSession(data, email)
  return requireValue(data.resetToken)
}

// Registration consumes the signup OTP atomically.
async function register(email, password, otp) {
  const data = await post('register', { email, password, otp })
  requireValue(data.message)
}

async function resetPassword(resetToken, newPassword) {
  requireValue(resetToken)
  const data = await post('reset-password', { resetToken, newPassword })
  requireValue(data.message)
  clearSession()
}

async function login(email, password) {
  return startSession(await post('login', { email, password }), email)
}

export default {
  login, register, sendOtp, verifyOtp, resetPassword,
  expiresAt, expireSession, logout: clearSession, clearSession, isAuthenticated, isAdmin, getCurrentUser,
}
