import test from 'node:test'
import assert from 'node:assert/strict'
import auth from './src/services/authService.js'

const email = 'example@example.test'
const session = { token: 'header.' + btoa(JSON.stringify({ exp: Math.floor(Date.now()/1000) + 300 })) + '.signature', role: 'STUDENT', message: 'OK', fullName: 'Example' }
const storage = new Map()
Object.defineProperty(globalThis, 'localStorage', { value: {
  getItem: key => storage.get(key),
  setItem: (key, value) => storage.set(key, value),
  removeItem: key => storage.delete(key),
} })

function respond(data, status = 200) {
  const calls = []
  globalThis.fetch = async (url, options) => {
    calls.push({ url, ...options })
    return Response.json(data, { status, headers: { 'Retry-After': '90' } })
  }
  return calls
}

test('both sign-in methods persist the Spring response only after success', async () => {
  for (const signIn of [() => auth.login(email, 'fixture'), () => auth.verifyOtp('login', email, '012345')]) {
    auth.logout()
    respond({}, 401)
    await assert.rejects(signIn)
    respond({ message: 'OK' })
    await assert.rejects(signIn)
    assert.equal(auth.isAuthenticated(), false)
    respond(session)
    assert.deepEqual(await signIn(), { ...session, email })
    assert.equal(auth.getCurrentUser().fullName, session.fullName)
    assert.equal(auth.isAuthenticated(), true)
  }
})

test('signup consumes the code once without a role or intermediate token', async () => {
  const calls = respond({ message: 'If eligible, a verification OTP will be sent.' })
  await auth.sendOtp('signup', email)
  await auth.register(email, 'example-password', '012345')
  assert.equal(calls.length, 2)
  assert.match(calls[0].url, /send-signup-otp$/)
  assert.match(calls[1].url, /auth\/register$/)
  assert.deepEqual(Object.keys(JSON.parse(calls[1].body)).sort(), ['email', 'otp', 'password'])
  respond({}, 400)
  await assert.rejects(auth.register(email, 'example-password', '000000'))
})

test('reset requires a token and clears the old session', async () => {
  respond(session)
  await auth.login(email, 'fixture')
  await assert.rejects(auth.resetPassword('', 'fixture'))
  respond({ message: 'OK' })
  await assert.rejects(auth.verifyOtp('reset', email, '012345'))
  respond({ resetToken: 'reset' })
  const token = await auth.verifyOtp('reset', email, '012345')
  const reset = respond({ message: 'OK' })
  await auth.resetPassword(token, 'fixture')
  assert.equal(auth.isAuthenticated(), false)
  assert.match(reset[0].url, /auth\/reset-password$/)
  assert.deepEqual(JSON.parse(reset[0].body), { resetToken: token, newPassword: 'fixture' })
})

test('account verification uses the signed-in principal', async () => {
  auth.logout()
  await assert.rejects(auth.sendOtp('account', email))
  respond(session)
  await auth.login(email, 'fixture')
  respond({ message: 'Email already verified' })
  assert.equal((await auth.sendOtp('account', email)).verified, true)
  respond({}, 400)
  await assert.rejects(auth.verifyOtp('account', email, '012345'), /expired/)
  const calls = respond({ message: 'Email verified successfully' })
  await auth.verifyOtp('account', email, '012345')
  assert.ok(calls[0].headers.Authorization === 'Bearer ' + session.token)
  assert.deepEqual(JSON.parse(calls[0].body), { otp: '012345' })
})

test('missing and rate-limited endpoints reject', async () => {
  respond({}, 404)
  await assert.rejects(auth.sendOtp('login', email), /unavailable/)
  respond({}, 429)
  await assert.rejects(auth.sendOtp('reset', email), { retryAfter: 90 })
})


test('expired credentials, network failures and access denials fail closed', async () => {
  respond({ ...session, token: 'a.' + btoa('{"exp":1}') + '.b' })
  await assert.rejects(auth.login(email, 'fixture'))
  respond({}, 400)
  await assert.rejects(auth.resetPassword('expired', 'fixture'), { restart: true })
  respond({}, 403)
  await assert.rejects(auth.sendOtp('login', email), /Access denied/)
  respond({}, 503)
  await assert.rejects(auth.sendOtp('login', email), /unavailable/)
  globalThis.fetch = async () => { throw new TypeError('Network error') }
  await assert.rejects(auth.login(email, 'fixture'), TypeError)
  respond(session)
  await auth.login(email, 'fixture')
  respond({}, 401)
  await assert.rejects(auth.sendOtp('account', email))
  assert.equal(storage.size, 0)
})
