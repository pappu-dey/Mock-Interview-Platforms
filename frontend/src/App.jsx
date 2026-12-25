import { lazy, Suspense, useState, useEffect } from 'react'
import Navbar from './components/Navbar'
import Tripa from './components/Tripa/Tripa'
import AuthPage from './pages/Auth/AuthPage'
import Dashboard from './pages/Dashboard/Dashboard'
import LandingPage from './pages/LandingPage/LandingPage'
import Courses from './pages/Courses/Courses'
import AdminPanel from './pages/Admin/AdminPanel'
import authService from './services/authService'
import profileService from './services/profileService'

const Profile = lazy(() => import('./pages/Profile/Profile'))
const MockInterview = lazy(() => import('./pages/mockinterview/mockinterview'))
const Practice = lazy(() => import('./pages/Practice/Practice'))
const Performance = lazy(() => import('./pages/Performance/Performance'))
const Resume = lazy(() => import('./pages/Resume/Resume'))
const Companies = lazy(() => import('./pages/Companies/Companies'))
const Settings = lazy(() => import('./pages/Settings/Settings'))
const Support = lazy(() => import('./pages/Support/Support'))

// ─── Theme hook ────────────────────────────────────────────────────────────────
function useTheme() {
  const [theme, setTheme] = useState(() => {
    return localStorage.getItem('pp-theme') || 'light'
  })

  useEffect(() => {
    document.documentElement.setAttribute('data-theme', theme)
    localStorage.setItem('pp-theme', theme)
  }, [theme])

  const toggleTheme = () => setTheme((t) => (t === 'light' ? 'dark' : 'light'))

  return [theme, toggleTheme]
}

// ─── Thin router helper ────────────────────────────────────────────────────────
function normalizePath(pathname) {
  if (!pathname || pathname === '/') return '/'
  return pathname.length > 1 && pathname.endsWith('/') ? pathname.slice(0, -1) : pathname
}

function useRoute() {
  const [route, setRoute] = useState(() => normalizePath(window.location.pathname))

  const navigate = (href) => {
    const normalized = normalizePath(href)
    window.history.pushState({}, '', normalized)
    setRoute(normalized)
  }

  useEffect(() => {
    const handlePop = () => setRoute(normalizePath(window.location.pathname))
    window.addEventListener('popstate', handlePop)
    return () => window.removeEventListener('popstate', handlePop)
  }, [])

  return [route, navigate]
}

export default function App() {
  const [route, navigate] = useRoute()
  const [theme, toggleTheme] = useTheme()

  // ── Auth state ──────────────────────────────────────────────────────────────
  const [isAuthed, setIsAuthed] = useState(false)
  const [restore, setRestore] = useState(() => authService.getCurrentUser().token ? 'checking' : 'idle')
  const [user, setUser] = useState(() => authService.getCurrentUser())

  useEffect(() => {
    if (restore !== 'checking') return
    if (!authService.isAuthenticated()) {
      window.location.replace('/login')
      return
    }
    const controller = new AbortController()
    profileService.getProfile(controller.signal).then(() => {
      if (controller.signal.aborted) return
      setIsAuthed(true)
      setRestore('idle')
    }).catch(() => {
      if (!controller.signal.aborted) setRestore('failed')
    })
    return () => controller.abort()
  }, [restore])

  useEffect(() => {
    if (!isAuthed) return
    const token = user.token
    const check = () => {
      const left = authService.expiresAt(token) - Date.now()
      if (left <= 0) authService.expireSession(token)
      else timer = setTimeout(check, Math.min(left, 2147483647))
    }
    let timer
    check()
    return () => clearTimeout(timer)
  }, [isAuthed, user.token])

  function syncAuth() {
    const authed = authService.isAuthenticated()
    const currentUser = authService.getCurrentUser()
    setIsAuthed(authed)
    setUser(currentUser)
    // After login, navigate to the dashboard unless already on /amiadmin or /admin
    if (authed && route !== '/amiadmin' && route !== '/admin') {
      navigate(authService.isAdmin() ? '/admin' : '/dashboard')
    }
  }

  function handleLogout() {
    authService.logout()
    setIsAuthed(false)
    setUser({})
    navigate('/')
  }

  function handleNavigate(href) {
    // scroll to top on navigation
    window.scrollTo({ top: 0, behavior: 'smooth' })
    navigate(href)
  }

  // ── Page rendering ──────────────────────────────────────────────────────────
  if (restore !== 'idle') return <main className="container auth-page">
    <div className="form-container">
      <h1 className="brand">PrepPilot</h1>
      {restore === 'checking' ? <p role="status">Checking your session...</p> : <>
        <p role="alert">Could not check your session. Check your connection and try again.</p>
        <button className="submit-btn" onClick={() => setRestore('checking')}>Retry</button>
        <button className="submit-btn" onClick={() => {
          authService.logout()
          window.location.replace('/login')
        }}>Sign in again</button>
      </>}
    </div>
  </main>

  let page
  const isAdmin = isAuthed && authService.isAdmin()
  const isAdminRoute = route === '/amiadmin' || route === '/admin'

  // ── /amiadmin & /admin route — strictly guarded by ADMIN role ──────────────
  if (isAdminRoute) {
    if (!isAuthed) {
      // Not logged in → show login
      page = <AuthPage onNavigate={handleNavigate} key={route} route={route} onLoginSuccess={syncAuth} />
    } else if (!isAdmin) {
      // Logged in but not an ADMIN role → show "you are not an admin"
      page = (
        <div className="admin-denied" style={{ minHeight: '100vh', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', textAlign: 'center', padding: '2rem' }}>
          <div className="admin-denied__icon" style={{ fontSize: '3rem', marginBottom: '0.75rem' }}>🚫</div>
          <h1>you are not an admin</h1>
          <p style={{ opacity: 0.75, marginBottom: '1.5rem' }}>This area is restricted to users with the ADMIN role.</p>
          <button
            className="admin-denied__btn"
            onClick={() => handleNavigate('/dashboard')}
          >
            ← Back to Dashboard
          </button>
        </div>
      )
    } else {
      page = <AdminPanel onNavigate={handleNavigate} />
    }
  } else if (!isAuthed && ['/dashboard', '/profile', '/resume', '/performance', '/settings', '/interview'].includes(route)) {
    page = <AuthPage onNavigate={handleNavigate} key={route} route={route} onLoginSuccess={syncAuth} />
  } else if (route === '/practice') {
    page = <Practice />
  } else if (route === '/performance') {
    page = <Performance />
  } else if (route === '/resume') {
    page = <Resume onNavigate={handleNavigate} />
  } else if (route === '/companies') {
    page = <Companies />
  } else if (route === '/settings') {
    page = <Settings />
  } else if (route === '/support') {
    page = <Support />
  } else if (route === '/courses') {
    page = <Courses />
  } else if (isAuthed) {
    if (route === '/profile') {
      page = <Profile user={user} onLogout={handleLogout} />
    } else if (route === '/interview') {
      page = <MockInterview />
    } else {
      // authenticated default → Dashboard
      page = <Dashboard onNavigate={handleNavigate} onLogout={handleLogout} user={user} theme={theme} toggleTheme={toggleTheme} />
    }
  } else {
    if (route === '/login' || route === '/register' || route === '/forgot-password') {
      page = <AuthPage onNavigate={handleNavigate} key={route} route={route} onLoginSuccess={syncAuth} />
    } else {
      // public default → landing page
      page = <LandingPage onNavigate={handleNavigate} />
    }
  }

  return (
    <>
      {!isAuthed && !isAdminRoute && (
        <Navbar
          isAuthenticated={isAuthed}
          user={user}
          onLogout={handleLogout}
          onNavigate={handleNavigate}
        />
      )}
      <main>
        <Suspense fallback={<div className="section-loading" aria-label="Loading page" aria-busy="true"><div className="skeleton-line skeleton-line--medium" /><div className="skeleton-block section-loading__panel" /></div>}>
          {page}
        </Suspense>
      </main>
      {/* Tripa AI chatbot — shown on all pages except admin */}
      {!isAdminRoute && <Tripa />}
    </>
  )
}
