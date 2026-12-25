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
  const response = await fetch(API_BASE_URL + base + path, {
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
    if (account && [401, 403].includes(status)) throw new Error('Please sign in again.')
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

/**
 * Returns true if a JWT token exists in localStorage.
 * NOTE: this is a client-side check only — the token is NOT re-verified here.
 */
function isAuthenticated() {
  const token = localStorage.getItem(KEYS.TOKEN)
  if (token === 'mock-jwt-token-for-test-user') {
    clearSession()
    return false
  }
  return Boolean(token)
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
  requireValue(data.token)
  if (typeof data.role !== 'string' || !/^(ROLE_)?(STUDENT|ADMIN|COMPANY)$/i.test(data.role)) throw new Error(unavailable)
  localStorage.removeItem('mock_practice_state')
  saveSession({ ...data, email })
  return { ...data, email }
}

// Public OTP contracts are pending Spring support. Never fall back to email-only recovery.
async function sendOtp(purpose, email) {
  const data = purpose === 'account'
    ? await post('send', undefined, true)
    : await post('send-' + purpose + '-otp', { email })
  requireValue(data.message)
  return { verified: purpose === 'account' && data.message === 'Email already verified' }
}

async function verifyOtp(purpose, email, otp) {
  if (purpose === 'account') {
    const data = await post('verify', { otp }, true)
    if (data.message !== 'Email verified successfully') throw new Error(unavailable)
    return
  }
  const data = await post('verify-' + purpose + '-otp', { email, otp })
  if (purpose === 'login') return startSession(data, email)
  return requireValue(purpose === 'signup' ? data.signupToken : data.resetToken)
}

async function register(email, password, role, signupToken) {
  requireValue(signupToken)
  if (!['student', 'company'].includes(role)) throw new Error('Invalid account type.')
  const data = await post('register', { email, password, role, signupToken })
  requireValue(data.message)
}

async function resetPassword(resetToken, newPassword) {
  requireValue(resetToken)
  const data = await post('reset-password', { resetToken, newPassword })
  requireValue(data.message)
}

async function login(email, password) {
  return startSession(await post('login', { email, password }), email)
}

export default {
  login, register, sendOtp, verifyOtp, resetPassword,
  logout: clearSession, clearSession, isAuthenticated, isAdmin, getCurrentUser,
}
