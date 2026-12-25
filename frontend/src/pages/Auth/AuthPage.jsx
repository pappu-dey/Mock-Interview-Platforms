import { useState, useEffect } from 'react'
import './AuthPage.css'
import authService from '../../services/authService'
import OtpInput, { Countdown } from './OtpInput'

function PasswordField({ id, value, onChange, placeholder = '••••••••', autoComplete }) {
  const [visible, setVisible] = useState(false)
  return (
    <div className="input-wrap">
      <input
        id={id}
        type={visible ? 'text' : 'password'}
        placeholder={placeholder}
        required
        value={value}
        onChange={onChange}
        autoComplete={autoComplete}
      />
      <button
        type="button"
        className="peek-btn"
        onClick={() => setVisible((v) => !v)}
        aria-label={visible ? 'Hide password' : 'Show password'}
        aria-pressed={visible}

      >
        {visible ? 'Hide' : 'Show'}
      </button>
    </div>
  )
}


const emptyCode = Array(6).fill('')

function Choices({ label, options, value, onChange }) {
  return <div className="form-toggle" role="group" aria-label={label}>
    {Object.entries(options).map(([key, text]) =>
      <button key={key} type="button" aria-pressed={value === key}
        className={value === key ? 'active' : ''} onClick={() => onChange(key)}>{text}</button>)}
  </div>
}

export function AuthForm({ initialMode, accountEmail = '', verified, onLoginSuccess }) {
  const [mode, setMode] = useState(initialMode)
  const [step, setStep] = useState('details')
  const [email, setEmail] = useState(accountEmail)
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [role, setRole] = useState('student')
  const [digits, setDigits] = useState(emptyCode)
  const [resetToken, setResetToken] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [sent, setSent] = useState(null)
  const [blockedUntil, setBlockedUntil] = useState(0)
  const [now, setNow] = useState(Date.now)
  const account = mode === 'account'
  const signup = mode === 'signup'
  const passwordLogin = mode === 'password'
  const checking = step === 'otp'
  const choosingPassword = (signup && step === 'details') || step === 'new'
  const address = email.trim()
  const otp = digits.join('')
  const remaining = deadline => Math.max(0, Math.ceil((deadline - now) / 1000))
  const retry = remaining(blockedUntil)
  const cooldown = sent?.email === address && sent.mode === mode ? remaining(sent.at + 60000) : 0
  const expiry = sent ? remaining(sent.at + 300000) : 0
  const ticking = Boolean(retry || cooldown || (checking && expiry))

  useEffect(() => {
    if (!ticking) return
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [ticking])

  function changeMode(next) {
    setMode(next)
    setStep('details')
    setError('')
    setDigits(emptyCode)
    setPassword('')
    setConfirm('')
    setResetToken('')
  }

  function finish() {
    changeMode(mode)
    setStep('done')
  }

  async function submit(event, resend = false) {
    event.preventDefault()
    if (busy || retry) return
    setError('')
    if (choosingPassword && (password.trim().length < 8 || password !== confirm)) {
      setError(password !== confirm ? 'Passwords do not match.' : 'Use at least 8 characters.')
      return
    }
    setBusy(true)
    try {
      if (passwordLogin) {
        await authService.login(address, password)
        onLoginSuccess()
      } else if (step === 'new') {
        await authService.resetPassword(resetToken, password)
        finish()
      } else if (checking && !resend) {
        if (!expiry || otp.length !== 6) return
        const result = await authService.verifyOtp(mode, address, otp)
        if (mode === 'login') return onLoginSuccess()
        if (mode === 'reset') {
          setResetToken(result)
          setDigits(emptyCode)
          setStep('new')
        } else {
          if (signup) {
            // The server may consume a valid OTP even when registration fails.
            setDigits(emptyCode)
            await authService.register(address, password, role, result)
          }
          finish()
        }
      } else {
        if (cooldown) return
        const result = await authService.sendOtp(mode, address)
        if (result.verified) return finish()
        const at = Date.now()
        setNow(at)
        setSent({ at, email: address, mode })
        setDigits(emptyCode)
        setStep('otp')
      }
    } catch (err) {
      if (err.retryAfter) {
        setNow(Date.now())
        setBlockedUntil(Date.now() + err.retryAfter * 1000)
      }
      setError(err instanceof TypeError ? 'Unable to connect. Please try again.' : err.message)
    } finally {
      setBusy(false)
    }
  }

  if (account && (verified === true || step === 'done')) {
    return <p role="status">Email: Verified</p>
  }
  if (step === 'done') return <div className="form">
    <p className="alert alert-success" role="status">{signup
      ? 'Email verified. Your account is ready.' : 'Your password has been reset.'}</p>
    <button className="submit-btn" onClick={() => changeMode('password')}>Return to login</button>
  </div>

  const strength = password.length < 8 ? 'Weak' :
    password.length >= 12 && /\d/.test(password) && /[^a-z0-9]/i.test(password) ? 'Strong' : 'Fair'
  const action = checking ? { login: 'Verify & Sign In', signup: 'Verify & Register', account: 'Verify email', reset: 'Verify OTP' }[mode]
    : passwordLogin ? 'Sign in' : step === 'new' ? 'Reset password' : 'Send OTP'
  const waiting = retry || (!checking && !passwordLogin && step !== 'new' && cooldown)

  return <form onSubmit={submit} aria-busy={busy}>
    <fieldset className="form auth-fields" disabled={busy} key={mode + step}>
      {account ? <p>Email verification &middot; {verified === false ? 'Not Verified' : 'Status unavailable'}</p>
        : mode === 'reset' ? <h2>Reset password</h2>
        : !checking && <>
          <Choices label="Account access" options={{ password: 'Login', signup: 'Sign up' }}
            value={signup ? mode : 'password'} onChange={changeMode} />
          {!signup && <Choices label="Sign in with" options={{ password: 'Password', login: 'Email OTP' }}
            value={mode} onChange={changeMode} />}
        </>}
      {step === 'details' && !account && <>
        <label className="field-label" htmlFor="auth-email">Email</label>
        <input id="auth-email" type="email" autoComplete="email" required autoFocus
          pattern="[^@\s]+@[^@\s]+\.[^@\s]+" title="Enter an email such as name@example.com"
          value={email} onChange={e => { setEmail(e.target.value); setError('') }} />
      </>}
      {step === 'new' && <p role="status">Code verified. Choose a new password.</p>}
      {(passwordLogin || choosingPassword) && <>
        <label className="field-label" htmlFor="auth-password">{step === 'new' ? 'New password' : 'Password'}</label>
        <PasswordField id="auth-password" value={password} onChange={e => { setPassword(e.target.value); setError('') }}
          autoComplete={passwordLogin ? 'current-password' : 'new-password'} />
      </>}
      {choosingPassword && <>
        <small>8 characters minimum {password && ' / Strength: ' + strength}</small>
        <label className="field-label" htmlFor="auth-confirm">Confirm password</label>
        <PasswordField id="auth-confirm" value={confirm} autoComplete="new-password"
          onChange={e => { setConfirm(e.target.value); setError('') }} />
        {confirm && confirm !== password && <small role="status">Passwords do not match.</small>}
        {signup && <Choices label="Account type" options={{ student: 'Student', company: 'Company' }}
          value={role} onChange={setRole} />}
      </>}
      {passwordLogin && <button className="forgot" type="button" onClick={() => changeMode('reset')}>Forgot password?</button>}
      {checking && <>
        <p role="status">If eligible, you will receive a six-digit code at <strong>{address}</strong>.</p>
        <OtpInput key={sent.at} digits={digits} onChange={next => { setDigits(next); setError('') }} />
        {expiry ? <small>Code expires in <Countdown seconds={expiry} /></small>
          : <p role="alert">OTP expired. Request a new code.</p>}
      </>}
      {error && <div className="alert alert-error" role="alert">{error}</div>}
      <button className="submit-btn" disabled={Boolean(waiting || (checking && (!expiry || otp.length !== 6)))}>
        {busy ? <><span className="spinner" /> Working...</> : waiting ? <>Retry in <Countdown seconds={waiting} /></> : action}
      </button>
      {checking && <>
        <button type="button" className="forgot" disabled={Boolean(cooldown || retry)}
          onClick={e => submit(e, true)}>Resend OTP {cooldown > 0 && <Countdown seconds={cooldown} />}</button>
        {!account && <button type="button" className="forgot" onClick={() => {
          setStep('details'); setDigits(emptyCode); setError('')
        }}>Change email</button>}
      </>}
      {mode !== 'password' && !account && <button type="button" className="forgot"
        onClick={() => changeMode('password')}>Back to password login</button>}
    </fieldset>
  </form>
}

export default function AuthPage({ route, onLoginSuccess }) {
  const initialMode = route === '/register' ? 'signup' : route === '/forgot-password' ? 'reset' : 'password'
  return <div className="container auth-page">
    <div className="form-container">
      <div className="corner-tag">AUTH.001</div>
      <h1 className="brand">PrepPilot</h1>
      <AuthForm initialMode={initialMode} onLoginSuccess={onLoginSuccess} />
    </div>
  </div>
}
