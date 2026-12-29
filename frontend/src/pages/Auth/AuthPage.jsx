import { useState, useEffect } from 'react'
import './AuthPage.css'
import profileService from '../../services/profileService'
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

function PasswordStrengthIndicator({ password, bytes }) {
  const strong = password.length >= 20 || (/[0-9]/.test(password) && /[^a-z0-9]/i.test(password))
  const level = password.length < 15 || bytes > 72 ? 1 : strong ? 3 : 2
  return <div className="auth-strength">
    <small>At least 15 characters &middot; {bytes}/72 UTF-8 bytes</small>
    {password && <small><meter min="0" max="3" value={level} aria-label="Password strength" />
      {['', 'Weak', 'Fair', 'Strong'][level]}</small>}
  </div>
}

function VerificationStatus({ email, verified }) {
  return <div className="auth-status" role="status">
    <strong>Email verification</strong>
    <span>{email}</span>
    <span className="auth-badge">{verified === true ? 'Verified' :
      verified === false ? 'Not Verified' : 'Status unavailable'}</span>
  </div>
}

function Choices({ label, options, value, onChange }) {
  return <div className="form-toggle" role="group" aria-label={label}>
    {Object.entries(options).map(([key, text]) =>
      <button key={key} type="button" aria-pressed={value === key}
        className={value === key ? 'active' : ''} onClick={() => onChange(key)}>{text}</button>)}
  </div>
}

export function AuthForm({ initialMode, accountEmail = '', verified, onVerified, onLoginSuccess, onNavigate }) {
  const [mode, setMode] = useState(initialMode)
  const [step, setStep] = useState('details')
  const [email, setEmail] = useState(accountEmail)
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [resetDeadline, setResetDeadline] = useState(0)
  const [networkRetry, setNetworkRetry] = useState(null)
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
  const bytes = new TextEncoder().encode(password).length
  const resetSeconds = remaining(resetDeadline)
  const ticking = Boolean(resetSeconds || retry || cooldown || (checking && expiry))

  useEffect(() => {
    if (!ticking) return
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [ticking])

  useEffect(() => {
    if (!resetDeadline) return
    const timer = setTimeout(() => {
      setResetToken('')
      setResetDeadline(0)
      setPassword('')
      setConfirm('')
      setStep('details')
      setNetworkRetry(null)
      setError('Your reset token expired. Request another code.')
    }, Math.max(0, resetDeadline - Date.now()))
    return () => clearTimeout(timer)
  }, [resetDeadline])

  useEffect(() => {
    if (account || step !== 'done') return
    const timer = setTimeout(() => window.location.replace('/login'), 2200)
    return () => clearTimeout(timer)
  }, [account, step])

  function changeMode(next) {
    setNetworkRetry(null)
    setResetDeadline(0)
    setMode(next)
    setStep('details')
    setError('')
    setDigits(emptyCode)
    setPassword('')
    setConfirm('')
    setResetToken('')
  }

  function finish() {
    if (account) onVerified?.()
    changeMode(mode)
    setStep('done')
  }

  async function submit(event, resend = false) {
    event.preventDefault()
    if (busy || retry) return
    setError('')
    setNetworkRetry(null)
    if (step === 'new' && Date.now() >= resetDeadline) return
    if (choosingPassword && (password.length < 15 || bytes > 72 || password !== confirm)) {
      setError(password !== confirm ? 'Passwords do not match.' : 'Use at least 15 characters and at most 72 UTF-8 bytes.')
      return
    }
    setBusy(true)
    try {
      if (passwordLogin) {
        const session = await authService.login(address, password)
        if (session.role === 'STUDENT') {
          // A profile outage must not lock a student out of password login.
          const profile = await profileService.getProfile().catch(() => null)
          if (!authService.isAuthenticated()) return
          if (profile?.emailVerified === false) {
            changeMode('account')
            return
          }
        }
        onLoginSuccess()
      } else if (step === 'new') {
        await authService.resetPassword(resetToken, password)
        finish()
      } else if (checking && !resend) {
        if (!expiry || otp.length !== 6 || Date.now() >= sent.at + 300000) return
        if (signup) {
          await authService.register(address, password, otp)
          return finish()
        }
        const result = await authService.verifyOtp(mode, address, otp)
        if (mode === 'login') return onLoginSuccess()
        if (mode === 'reset') {
          const at = Date.now()
          setNow(at)
          setResetDeadline(at + 600000)
          setResetToken(result)
          setDigits(emptyCode)
          setStep('new')
        } else {
          finish()
        }
      } else {
        if (cooldown) return
        const result = await authService.sendOtp(mode, address)
        if (result.verified) return finish()
        const at = Date.now()
        setNow(at)
        setSent({ at, email: address, mode, message: result.message })
        setDigits(emptyCode)
        setStep('otp')
      }
    } catch (err) {
      if (err.restart) changeMode('reset')
      if (err instanceof TypeError) setNetworkRetry(resend)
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
    return <>
      <VerificationStatus email={address} verified />
      {onLoginSuccess && <>
        <p role="status">Email verified. You can use OTP next time you sign in.</p>
        <button className="submit-btn" onClick={onLoginSuccess}>Continue to dashboard</button>
      </>}
    </>
  }
  if (step === 'done') return <div className="form">
    <p className="alert alert-success" role="status">{signup
      ? 'Email verified. Your account is ready.' : 'Your password has been reset.'}</p>
    <button className="submit-btn" onClick={() => window.location.replace('/login')}>Return to login</button>
  </div>

  const steps = signup ? ['Details', 'Verify email'] : ['Email', 'Verify OTP', 'New password']
  const current = step === 'details' ? 0 : checking ? 1 : 2
  const action = checking ? { login: 'Verify & Sign In', signup: 'Verify & Create Account', account: 'Verify email', reset: 'Verify OTP' }[mode]
    : passwordLogin ? 'Sign in' : step === 'new' ? 'Reset password' : signup || account ? 'Verify Email' : 'Send OTP'
  const waiting = retry || (!checking && !passwordLogin && step !== 'new' && cooldown)

  return <form onSubmit={submit} aria-busy={busy}>
    <fieldset className="form auth-fields" disabled={busy} key={mode + step}>
      {account && onLoginSuccess && <>
        <h2>Enable OTP login</h2>
        <p>You are signed in. Verify your email once to use a code on future visits.</p>
      </>}
      {account ? <VerificationStatus email={address} verified={onLoginSuccess ? false : verified} />
        : mode === 'reset' ? <h2>Reset password</h2>
        : !checking && <>
          <Choices label="Account access" options={{ password: 'Login', signup: 'Sign up' }}
            value={signup ? mode : 'password'} onChange={next => {
              if (next === 'signup' && !signup) onNavigate('/register')
              else if (next === 'password' && signup) onNavigate('/login')
              else changeMode(next)
            }} />
          {!signup && <Choices label="Sign in with" options={{ password: 'Password', login: 'Email OTP' }}
            value={mode} onChange={changeMode} />}
        </>}
      {(signup || mode === 'reset') && <div className="auth-progress">
        <small>Step {current + 1} of {steps.length} &middot; {steps[current]}</small>
        <progress aria-label="Progress" value={current + 1} max={steps.length} />
      </div>}
      {mode === 'login' && !checking && <small>OTP login requires an active student account with a verified email. Already have an older account? Sign in with your password first to verify your email.</small>}
      {signup && !checking && <small>Create a student account.</small>}
      {step === 'details' && !account && <>
        <label className="field-label" htmlFor="auth-email">Email</label>
        <input id="auth-email" type="email" autoComplete="email" required autoFocus
          pattern="[^@\s]+@[^@\s]+\.[^@\s]+" title="Enter an email such as name@example.com"
          value={email} onChange={e => { setEmail(e.target.value); setError('') }} />
      </>}
      {step === 'new' && <p role="status">Code verified. Your reset token expires in 10 minutes. Time left: <Countdown seconds={resetSeconds} /></p>}
      {(passwordLogin || choosingPassword) && <>
        <label className="field-label" htmlFor="auth-password">{step === 'new' ? 'New password' : 'Password'}</label>
        <PasswordField id="auth-password" value={password} onChange={e => { setPassword(e.target.value); setError('') }}
          autoComplete={passwordLogin ? 'current-password' : 'new-password'} />
      </>}
      {choosingPassword && <>
        <PasswordStrengthIndicator password={password} bytes={bytes} />
        <label className="field-label" htmlFor="auth-confirm">Confirm password</label>
        <PasswordField id="auth-confirm" value={confirm} autoComplete="new-password"
          onChange={e => { setConfirm(e.target.value); setError('') }} />
        {confirm && confirm !== password && <small role="status">Passwords do not match.</small>}
      </>}
      {passwordLogin && <button className="forgot" type="button" onClick={() => onNavigate('/forgot-password')}>Forgot password?</button>}
      {checking && <>
        <p role="status">{sent.message} <strong>{address}</strong></p>
        {mode === 'login' && <small>No code? Sign in with your password and verify your email first.</small>}
        <OtpInput key={sent.at} digits={digits} onChange={next => { setDigits(next); setError('') }} />
        {expiry ? <small>Codes last 5 minutes. Time left: <Countdown seconds={expiry} /></small>
          : <p role="alert">OTP expired. Request a new code.</p>}
      </>}
      {error && <div className="alert alert-error" role="alert">{error}</div>}
      {error && networkRetry !== null && <button type="button" className="forgot"
        onClick={e => submit(e, networkRetry)}>Retry</button>}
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
      {account && onLoginSuccess && <button type="button" className="forgot"
        onClick={onLoginSuccess}>Skip for now</button>}
      {mode !== 'password' && !account && <button type="button" className="forgot"
        onClick={() => mode === 'login' ? changeMode('password') : onNavigate('/login')}>Back to password login</button>}
    </fieldset>
  </form>
}

export default function AuthPage({ route, onLoginSuccess, onNavigate }) {
  const initialMode = route === '/register' ? 'signup' : route === '/forgot-password' ? 'reset' : 'password'
  return <div className="container auth-page">
    <div className="form-container">
      <div className="corner-tag">AUTH.001</div>
      <h1 className="brand">PrepPilot</h1>
      <AuthForm onNavigate={onNavigate} initialMode={initialMode} onLoginSuccess={onLoginSuccess} />
    </div>
  </div>
}
