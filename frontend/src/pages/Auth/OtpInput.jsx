import { useRef } from 'react'

export function Countdown({ seconds }) {
  return <time>{Math.floor(seconds / 60)}:{String(seconds % 60).padStart(2, '0')}</time>
}

export default function OtpInput({ digits, onChange }) {
  const boxes = useRef([])
  function update(index, raw) {
    const values = raw.replace(/\D/g, '').slice(0, 6)
    if (raw && !values) return
    const start = values.length === 6 ? 0 : index
    const next = [...digits]
    next.splice(start, values.length || 1, ...(values || ['']))
    onChange(next.slice(0, 6))
    boxes.current[Math.min(5, start + values.length)]?.focus()
  }
  return <div className="otp-boxes" role="group" aria-label="Six-digit email code">
    {digits.map((digit, i) => <input key={i} ref={el => { boxes.current[i] = el }}
      autoFocus={i === 0} aria-label={'Digit ' + (i + 1) + ' of 6'}
      inputMode="numeric" autoComplete={i ? 'off' : 'one-time-code'}
      value={digit} onFocus={e => e.target.select()}
      onChange={e => update(i, e.target.value)}
      onPaste={e => { e.preventDefault(); update(i, e.clipboardData.getData('text')) }}
      onKeyDown={e => {
        if (e.key === 'Backspace' && !digit && i) {
          e.preventDefault()
          update(i - 1, '')
        } else if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
          e.preventDefault()
          boxes.current[i + (e.key === 'ArrowLeft' ? -1 : 1)]?.focus()
        } else if (/^[0-9]$/.test(e.key) && !e.ctrlKey && !e.metaKey) {
          e.preventDefault()
          update(i, e.key)
        }
      }} />)}
  </div>
}
