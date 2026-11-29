/**
 * pages/Admin/AdminPanel.jsx
 * ─────────────────────────────────────────────────────────────────────────────
 * Protected Admin Panel — accessible only to users with the ADMIN role.
 * Route guard in App.jsx is the primary lock; this component re-validates
 * on mount as a secondary security layer.
 */

import { useState, useEffect, useCallback } from 'react'
import authService from '../../services/authService'
import { authFetch } from '../../api/api'
import {
  CompaniesSection,
  QuestionsBankSection,
} from './AdminContentSections'
import Icon from './Icon'
import './AdminPanel.css'

const NAV_ITEMS = [
  // ── Dashboard ──
  { id: 'overview',     icon: 'home',      label: 'Overview',       group: 'main' },
  { id: 'users',        icon: 'users',     label: 'Users',          group: 'main' },
  { id: 'interviews',   icon: 'target',    label: 'Interviews',     group: 'main', badgeColor: 'green' },
  { id: 'analytics',    icon: 'chart',     label: 'Analytics',      group: 'main' },
  { id: 'reports',      icon: 'clipboard', label: 'Reports',        group: 'main' },
  { id: 'settings',     icon: 'settings',  label: 'Settings',       group: 'main' },
  // ── Content Management ──
  { id: 'allQuestions', icon: 'help',       label: 'Questions Bank', group: 'content' },
  { id: 'companies',    icon: 'building',   label: 'Companies',      group: 'content' },
  { id: 'aptitude',     icon: 'calculator', label: 'Aptitude Qs',    group: 'content' },
  { id: 'reasoning',    icon: 'bulb',       label: 'Reasoning Qs',   group: 'content' },
  { id: 'generalQs',    icon: 'chat',       label: 'General Qs',     group: 'content' },
  { id: 'javaQs',       icon: 'coffee',     label: 'Java Interview', group: 'content' },
  { id: 'sqlQs',        icon: 'database',   label: 'SQL Interview',  group: 'content' },
]

// Backend activity items only tell us a colour, so we pick a matching icon.
const ACTIVITY_ICONS = {
  green: 'checkCircle',
  orange: 'users',
  red: 'ban',
  blue: 'target',
  purple: 'star',
}

// ─── Helper: initials from name ────────────────────────────────────────────────
function initials(name) {
  return (name || '?').split(' ').map((n) => n[0]).join('').toUpperCase().slice(0, 2)
}

function StatusBadge({ status }) {
  return (
    <span className={`admin-table__badge ${status}`}>
      <span className="admin-table__badge-dot" />
      {status.charAt(0).toUpperCase() + status.slice(1)}
    </span>
  )
}
function RoleBadge({ role }) {
  return <span className={`admin-table__badge ${role}`}>{role.charAt(0).toUpperCase() + role.slice(1)}</span>
}

// ─── Overview Section ─────────────────────────────────────────────────────────
function OverviewSection({ onAddQuestion, dashboardStats, weeklyActivity, recentActivity }) {
  const maxChart = Math.max(1, ...weeklyActivity.map((day) => Math.max(day.users, day.interviews)))
  const cards = [
    { icon: 'users',  color: 'orange', label: 'Total Users',        value: dashboardStats.totalUsers },
    { icon: 'target', color: 'green',  label: 'Interview Sessions', value: dashboardStats.totalSessions },
    { icon: 'bolt',   color: 'blue',   label: 'Active Sessions',    value: dashboardStats.activeSessions },
    { icon: 'trophy', color: 'purple', label: 'Average Score',      value: `${dashboardStats.averageScore}%` },
  ]

  return (
    <>
      {/* Stat Cards */}
      <div className="admin-stats-grid">
        {cards.map((s) => (
          <div key={s.label} className="admin-stat-card">
            <div className="admin-stat-card__top">
              <div className={`admin-stat-card__icon ${s.color}`}><Icon name={s.icon} size={22} /></div>
            </div>
            <div className="admin-stat-card__text">
              <div className="admin-stat-card__value">{s.value}</div>
              <div className="admin-stat-card__label">{s.label}</div>
            </div>
          </div>
        ))}
      </div>

      {/* Chart + Activity */}
      <div className="admin-grid-2">
        <div className="admin-card">
          <div className="admin-card__header">
            <div>
              <div className="admin-card__title"><Icon name="trend" /> Weekly Activity</div>
              <div className="admin-card__subtitle">Users & interviews — last 7 days</div>
            </div>
          </div>
          <div className="admin-card__body">
            <div className="admin-chart">
              {weeklyActivity.map((d, i) => (
                <div key={i} className="admin-chart__bar-wrap">
                  <div
                    className="admin-chart__bar"
                    style={{ height: `${(d.users / maxChart) * 100}%` }}
                    title={`Users: ${d.users}`}
                  />
                  <div
                    className="admin-chart__bar secondary"
                    style={{ height: `${(d.interviews / maxChart) * 100}%` }}
                    title={`Interviews: ${d.interviews}`}
                  />
                </div>
              ))}
            </div>
            <div style={{ display: 'flex', marginTop: 8, gap: 10, padding: '0 4px' }}>
              {weeklyActivity.map((d, i) => (
                <div key={i} className="admin-chart__label" style={{ flex: 1 }}>{d.label}</div>
              ))}
            </div>
            <div className="admin-chart-legend">
              <div className="admin-chart-legend__item"><span className="admin-chart-legend__dot orange" /> Users</div>
              <div className="admin-chart-legend__item"><span className="admin-chart-legend__dot purple" /> Interviews</div>
            </div>
          </div>
        </div>

        <div className="admin-card">
          <div className="admin-card__header">
            <div className="admin-card__title"><Icon name="bell" /> Recent Activity</div>
          </div>
          <div className="admin-card__body">
            <div className="admin-activity">
              {recentActivity.length === 0 && (
                <div style={{ fontSize: 13, color: 'var(--ad-text-2)', padding: '12px 0' }}>Nothing new yet.</div>
              )}
              {recentActivity.map((a) => (
                <div key={a.id} className="admin-activity__item">
                  <div className={`admin-activity__icon ${a.color}`}>
                    <Icon name={ACTIVITY_ICONS[a.color] || 'activity'} size={16} />
                  </div>
                  <div className="admin-activity__text">
                    <strong>{a.text}</strong>
                    <span>{a.time ? new Date(a.time).toLocaleString() : ''}</span>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>

      {/* Platform Metrics + Quick Actions */}
      <div className="admin-grid-3">
        <div className="admin-card">
          <div className="admin-card__header">
            <div className="admin-card__title"><Icon name="chart" /> Platform Metrics</div>
          </div>
          <div className="admin-card__body">
            {[
              { icon: 'graduation', label: 'Students',         val: dashboardStats.students },
              { icon: 'building',   label: 'Company Profiles', val: dashboardStats.totalCompanies },
              { icon: 'help',       label: 'Questions',        val: dashboardStats.totalQuestions },
              { icon: 'users',      label: 'Active Users',     val: dashboardStats.activeUsers },
            ].map((m) => (
              <div key={m.label} className="admin-metric-row">
                <div className="admin-metric-row__label"><Icon name={m.icon} size={16} /><span>{m.label}</span></div>
                <div className="admin-metric-row__bar-wrap">
                  <div className="admin-metric-row__bar-fill" style={{ width: `${Math.min(100, dashboardStats.totalUsers ? (m.val / dashboardStats.totalUsers) * 100 : 0)}%` }} />
                </div>
                <div className="admin-metric-row__val">{m.val}</div>
              </div>
            ))}
          </div>
        </div>

        <div className="admin-card">
          <div className="admin-card__header">
            <div className="admin-card__title"><Icon name="bolt" /> Interview Stats</div>
          </div>
          <div className="admin-card__body">
            {[
              { icon: 'checkCircle', label: 'Completed',  val: dashboardStats.completedSessions, percent: dashboardStats.totalSessions ? dashboardStats.completedSessions / dashboardStats.totalSessions * 100 : 0 },
              { icon: 'target',      label: 'Active',     val: dashboardStats.activeSessions,    percent: dashboardStats.totalSessions ? dashboardStats.activeSessions / dashboardStats.totalSessions * 100 : 0 },
              { icon: 'chart',       label: 'Total',      val: dashboardStats.totalSessions,     percent: dashboardStats.totalSessions ? 100 : 0 },
              { icon: 'star',        label: 'Avg. Score', val: `${dashboardStats.averageScore} / 100`, percent: dashboardStats.averageScore },
            ].map((m) => (
              <div key={m.label} className="admin-metric-row">
                <div className="admin-metric-row__label"><Icon name={m.icon} size={16} /><span>{m.label}</span></div>
                <div className="admin-metric-row__bar-wrap">
                  <div className="admin-metric-row__bar-fill" style={{ width: `${m.percent}%` }} />
                </div>
                <div className="admin-metric-row__val">{m.val}</div>
              </div>
            ))}
          </div>
        </div>

        <div className="admin-card">
          <div className="admin-card__header">
            <div className="admin-card__title"><Icon name="compass" /> Quick Actions</div>
          </div>
          <div className="admin-card__body">
            <div className="admin-quick-actions">
              <button className="admin-qa-btn" id="admin-qa-add-question" onClick={onAddQuestion}>
                <Icon name="plus" size={22} />
                <span className="admin-qa-btn__label">Add Question</span>
              </button>
            </div>
          </div>
        </div>
      </div>
    </>
  )
}

// ─── Users Section ────────────────────────────────────────────────────────────
function UsersSection({ users, onRefresh, showToast, adminEmail }) {
  const [search, setSearch] = useState('')
  const [filterRole, setFilterRole] = useState('all')
  const [filterStatus, setFilterStatus] = useState('all')
  const [updating, setUpdating] = useState(null)

  const filtered = users.filter((u) => {
    const matchSearch = (u.name || '').toLowerCase().includes(search.toLowerCase()) ||
                        u.email.toLowerCase().includes(search.toLowerCase())
    const matchRole   = filterRole === 'all'   || u.role === filterRole
    const matchStatus = filterStatus === 'all' || (u.active ? 'active' : 'inactive') === filterStatus
    return matchSearch && matchRole && matchStatus
  })

  async function toggleStatus(user) {
    setUpdating(user.id)
    try {
      await authFetch(`/api/admin/users/${user.id}/status`, {
        method: 'PUT',
        body: JSON.stringify({ active: !user.active }),
      })
      await onRefresh()
      showToast(`User ${user.active ? 'deactivated' : 'activated'}`)
    } catch (error) {
      showToast(error.message || 'Unable to update user status')
    } finally {
      setUpdating(null)
    }
  }

  return (
    <div className="admin-card">
      <div className="admin-card__header">
        <div>
          <div className="admin-card__title"><Icon name="users" /> User Management</div>
          <div className="admin-card__subtitle">{filtered.length} of {users.length} users shown</div>
        </div>
        <button
          className="admin-card__action"
          id="admin-export-users-btn"
          onClick={() => downloadCsv('users.csv', [['Name', 'Email', 'Role', 'Status', 'Joined'], ...users.map((user) => [user.name, user.email, user.role, user.active ? 'Active' : 'Inactive', user.joined])])}
        >
          <Icon name="download" size={14} /> Export CSV
        </button>
      </div>

      {/* Filters */}
      <div style={{ padding: '4px 20px 14px', display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <div className="cm-search" style={{ flex: 1, minWidth: 180 }}>
          <span className="cm-search__icon"><Icon name="search" size={15} /></span>
          <input
            id="admin-user-search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search users…"
            style={{ width: '100%' }}
          />
        </div>
        {['all', 'student', 'company'].map((r) => (
          <button key={r} className={`cm-pill${filterRole === r ? ' active' : ''}`} onClick={() => setFilterRole(r)}>
            {r === 'all' ? 'All roles' : r.charAt(0).toUpperCase() + r.slice(1)}
          </button>
        ))}
        {['all', 'active', 'inactive'].map((s) => (
          <button key={s} className={`cm-pill${filterStatus === s ? ' active' : ''}`} onClick={() => setFilterStatus(s)}>
            {s === 'all' ? 'All status' : s.charAt(0).toUpperCase() + s.slice(1)}
          </button>
        ))}
      </div>

      <div className="admin-table-wrap">
        <table className="admin-table">
          <thead>
            <tr>
              <th>User</th>
              <th>Role</th>
              <th>Status</th>
              <th>Joined</th>
              <th>Interviews</th>
              <th>Avg Score</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            {filtered.map((u) => (
              <tr key={u.id}>
                <td>
                  <div className="admin-table__user">
                    <div className="admin-table__avatar">{initials(u.name)}</div>
                    <div className="admin-table__user-info">
                      <strong>{u.name}</strong>
                      <span>{u.email}</span>
                    </div>
                  </div>
                </td>
                <td><RoleBadge role={u.role} /></td>
                <td><StatusBadge status={u.active ? 'active' : 'inactive'} /></td>
                <td style={{ color: 'var(--ad-text-2)', fontSize: 12 }}>{u.joined ? new Date(u.joined).toLocaleDateString() : '—'}</td>
                <td style={{ fontWeight: 600 }}>{u.interviews}</td>
                <td style={{ color: u.score >= 80 ? 'var(--ad-success)' : u.score >= 60 ? 'var(--ad-warning)' : 'var(--ad-text-2)', fontWeight: 600 }}>
                  {u.score > 0 ? `${u.score}%` : '—'}
                </td>
                <td>
                  <div className="admin-table__actions">
                    <button
                      className="admin-table__btn ban"
                      disabled={updating === u.id || u.role === 'admin' || u.email === adminEmail}
                      onClick={() => toggleStatus(u)}
                    >
                      {updating === u.id ? 'Saving…' : u.active ? 'Deactivate' : 'Activate'}
                    </button>
                  </div>
                </td>
              </tr>
            ))}
            {filtered.length === 0 && (
              <tr>
                <td colSpan={7} style={{ textAlign: 'center', padding: 32, color: 'var(--ad-text-2)' }}>
                  No users match the current filters
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  )
}

// ─── Interviews Section ───────────────────────────────────────────────────────
function InterviewsSection({ sessions }) {
  return (
    <div className="admin-card">
      <div className="admin-card__header">
        <div>
          <div className="admin-card__title"><Icon name="target" /> Interview Sessions</div>
          <div className="admin-card__subtitle">All recorded mock interview sessions</div>
        </div>
      </div>
      <div className="admin-table-wrap">
        <table className="admin-table">
          <thead>
            <tr>
              <th>Candidate</th>
              <th>Topic</th>
              <th>Score</th>
              <th>Duration</th>
              <th>Status</th>
            </tr>
          </thead>
          <tbody>
            {sessions.map((s) => (
              <tr key={s.id}>
                <td>
                  <div className="admin-table__user">
                    <div className="admin-table__avatar">{initials(s.user || s.email)}</div>
                    <div className="admin-table__user-info">
                      <strong>{s.user}</strong>
                      <span>{s.email}</span>
                    </div>
                  </div>
                </td>
                <td style={{ color: 'var(--ad-text-2)', fontSize: 13 }}>{s.topic}</td>
                <td style={{ color: s.score >= 80 ? 'var(--ad-success)' : s.score >= 60 ? 'var(--ad-warning)' : s.score > 0 ? 'var(--ad-danger)' : 'var(--ad-text-2)', fontWeight: 700 }}>
                  {s.score > 0 ? `${s.score}%` : '—'}
                </td>
                <td style={{ color: 'var(--ad-text-2)', fontSize: 12 }}>{s.duration}</td>
                <td><StatusBadge status={s.status} /></td>
              </tr>
            ))}
            {sessions.length === 0 && (
              <tr><td colSpan={5} style={{ textAlign: 'center', padding: 32, color: 'var(--ad-text-2)' }}>No interview sessions yet.</td></tr>
            )}
          </tbody>
        </table>
      </div>
    </div>
  )
}

// ─── Analytics Section ────────────────────────────────────────────────────────
function AnalyticsSection({ monthlyRegistrations, stats }) {
  const months = monthlyRegistrations.map((item) => item.label)
  const vals = monthlyRegistrations.map((item) => item.users)
  const maxV = Math.max(1, ...vals)
  const total = vals.reduce((sum, value) => sum + value, 0)
  const peakIndex = vals.indexOf(maxV)

  return (
    <div className="admin-card">
      <div className="admin-card__header">
        <div>
          <div className="admin-card__title"><Icon name="chart" /> Growth Analytics</div>
          <div className="admin-card__subtitle">Monthly registrations — last 6 months</div>
        </div>
      </div>
      <div className="admin-card__body">
        <div className="admin-chart" style={{ height: 180 }}>
          {vals.map((v, i) => (
            <div key={i} className="admin-chart__bar-wrap">
              <div
                className="admin-chart__bar"
                style={{ height: `${(v / maxV) * 100}%`, maxWidth: 40 }}
                title={`${months[i]}: ${v} users`}
              />
            </div>
          ))}
        </div>
        <div style={{ display: 'flex', gap: 10, marginTop: 8, padding: '0 4px' }}>
          {months.map((m, i) => (
            <div key={i} className="admin-chart__label" style={{ flex: 1 }}>{m}</div>
          ))}
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 12, marginTop: 24 }}>
          {[
            { label: 'Users in period',    val: total,                  icon: 'trend' },
            { label: 'Total users',        val: stats.totalUsers,       icon: 'users' },
            { label: 'Peak month',         val: months[peakIndex] || '—', icon: 'trophy' },
            { label: 'Interview sessions', val: stats.totalSessions,    icon: 'target' },
          ].map((m) => (
            <div key={m.label} style={{ background: 'var(--ad-bg)', borderRadius: 14, padding: '14px 16px', textAlign: 'center' }}>
              <div style={{ color: 'var(--ad-accent)', display: 'flex', justifyContent: 'center', marginBottom: 6 }}><Icon name={m.icon} size={22} /></div>
              <div style={{ fontSize: 20, fontWeight: 800 }}>{m.val}</div>
              <div style={{ fontSize: 11, color: 'var(--ad-text-2)', marginTop: 3 }}>{m.label}</div>
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}

// ─── Reports Section ──────────────────────────────────────────────────────────
function downloadCsv(filename, rows) {
  const csv = rows.map((row) => row.map((value) => {
    const text = String(value ?? '')
    const safeText = /^[=+\-@]/.test(text) ? `'${text}` : text
    return `"${safeText.replaceAll('"', '""')}"`
  }).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  URL.revokeObjectURL(url)
}

function ReportsSection({ users, sessions }) {
  const reports = [
    { name: 'Users', count: users.length, icon: 'users', exportRows: [['Name', 'Email', 'Role', 'Status', 'Joined'], ...users.map((user) => [user.name, user.email, user.role, user.active ? 'Active' : 'Inactive', user.joined])] },
    { name: 'Interview Sessions', count: sessions.length, icon: 'target', exportRows: [['Candidate', 'Email', 'Topic', 'Score', 'Duration', 'Status'], ...sessions.map((session) => [session.user, session.email, session.topic, session.score, session.duration, session.status])] },
  ]
  return (
    <div className="admin-card">
      <div className="admin-card__header">
        <div>
          <div className="admin-card__title"><Icon name="clipboard" /> Reports</div>
          <div className="admin-card__subtitle">Download your data as CSV files</div>
        </div>
      </div>
      <div className="admin-card__body">
        {reports.map((r) => (
          <div key={r.name} className="admin-metric-row">
            <div className="admin-metric-row__label">
              <Icon name={r.icon} size={18} />
              <span>
                <strong style={{ display: 'block', color: 'var(--ad-text)', fontSize: 13 }}>{r.name}</strong>
                <span style={{ fontSize: 11, color: 'var(--ad-text-3)' }}>{r.count} records</span>
              </span>
            </div>
            <button className="admin-table__btn view" onClick={() => downloadCsv(`${r.name.toLowerCase().replaceAll(' ', '-')}.csv`, r.exportRows)}>
              <Icon name="download" size={14} /> CSV
            </button>
          </div>
        ))}
      </div>
    </div>
  )
}

// ─── Settings Section ─────────────────────────────────────────────────────────
function AdminSettingsSection({ adminEmail, stats, connected }) {
  return (
    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(300px, 1fr))', gap: 18 }}>
      <div className="admin-card">
        <div className="admin-card__header">
          <div className="admin-card__title"><Icon name="database" /> Live Database</div>
        </div>
        <div className="admin-card__body">
          {[
            { label: 'Connection', value: connected ? 'Connected' : 'Unavailable', icon: connected ? 'checkCircle' : 'ban' },
            { label: 'Auto-refresh', value: 'Every 15 seconds', icon: 'refresh' },
            { label: 'Users', value: stats.totalUsers, icon: 'users' },
            { label: 'Interview sessions', value: stats.totalSessions, icon: 'target' },
            { label: 'Questions', value: stats.totalQuestions, icon: 'help' },
            { label: 'Company records', value: stats.totalCompanies, icon: 'building' },
          ].map((item) => (
            <div key={item.label} className="admin-metric-row">
              <div className="admin-metric-row__label"><Icon name={item.icon} size={16} /><span>{item.label}</span></div>
              <div className="admin-metric-row__val">{item.value}</div>
            </div>
          ))}
        </div>
      </div>
      <div className="admin-card">
        <div className="admin-card__header">
          <div className="admin-card__title"><Icon name="crown" /> Admin Info</div>
        </div>
        <div className="admin-card__body">
          {[
            { label: 'Admin Email', val: adminEmail, icon: 'mail' },
            { label: 'Role', val: 'Administrator', icon: 'crown' },
            { label: 'Database', val: 'MySQL via Spring API', icon: 'database' },
          ].map((r) => (
            <div key={r.label} className="admin-metric-row">
              <div className="admin-metric-row__label"><Icon name={r.icon} size={16} /><span>{r.label}</span></div>
              <div className="admin-metric-row__val">{r.val}</div>
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}

// ─── Main AdminPanel Component ────────────────────────────────────────────────
export default function AdminPanel({ onNavigate }) {
  const [activeNav, setActiveNav] = useState('overview')
  const [sidebarOpen, setSidebarOpen] = useState(false)
  const [toast, setToast] = useState(null)
  const [addQuestionRequest, setAddQuestionRequest] = useState(0)
  const [handledQuestionRequest, setHandledQuestionRequest] = useState(0)
  const [dashboardData, setDashboardData] = useState({
    stats: { totalUsers: 0, students: 0, activeUsers: 0, totalSessions: 0, completedSessions: 0, activeSessions: 0, averageScore: 0, totalQuestions: 0, totalCompanies: 0 },
    users: [],
    sessions: [],
    weeklyActivity: [],
    monthlyRegistrations: [],
    recentActivity: [],
  })
  const [isRefreshing, setIsRefreshing] = useState(false)
  const [refreshVersion, setRefreshVersion] = useState(0)
  const [dataError, setDataError] = useState('')
  const [hasLoaded, setHasLoaded] = useState(false)

  // ── Secondary auth guard ─────────────────────────────────────────────────────
  const isAuthorised = authService.isAdmin()
  const currentUser = authService.getCurrentUser()
  const adminEmail = currentUser?.email || 'Admin'
  const adminName = currentUser?.fullName || adminEmail

  // ── Toast helper ─────────────────────────────────────────────────────────────
  const showToast = useCallback((msg) => {
    setToast(msg)
    setTimeout(() => setToast(null), 3000)
  }, [])

  const refreshDashboard = useCallback(async (silent = false) => {
    if (!silent) setIsRefreshing(true)
    try {
      const data = await authFetch('/api/admin/dashboard')
      setDashboardData(data)
      setDataError('')
      setHasLoaded(true)
    } catch (error) {
      setDataError(error.message || 'Unable to load admin data')
      if (!silent) showToast(error.message || 'Unable to load admin data')
    } finally {
      if (!silent) setIsRefreshing(false)
    }
  }, [showToast])
  const requestAddQuestion = useCallback(() => {
    setActiveNav('allQuestions')
    setAddQuestionRequest((request) => request + 1)
  }, [])
  const refreshAllData = useCallback(() => {
    setRefreshVersion((version) => version + 1)
    return refreshDashboard()
  }, [refreshDashboard])
  const markQuestionRequestHandled = useCallback((request) => {
    setHandledQuestionRequest(request)
  }, [])

  useEffect(() => {
    const initialLoad = setTimeout(() => refreshDashboard(), 0)
    const timer = setInterval(() => refreshDashboard(true), 15000)
    return () => {
      clearTimeout(initialLoad)
      clearInterval(timer)
    }
  }, [refreshDashboard])

  function handleNav(id) {
    setActiveNav(id)
    setSidebarOpen(false)
  }

  const firstName = (adminName || '').split(/[ @]/)[0] || 'there'

  const SECTION_LABELS = {
    overview:     { title: `Welcome back, ${firstName}`, subtitle: 'Here’s how your platform is doing today' },
    users:        { title: 'Users',                subtitle: 'Search, filter and manage everyone' },
    interviews:   { title: 'Interview Sessions',   subtitle: 'All mock interview history' },
    analytics:    { title: 'Analytics',            subtitle: 'Growth trends at a glance' },
    reports:      { title: 'Reports',              subtitle: 'Download your data' },
    settings:     { title: 'Settings',             subtitle: 'Database status and refresh info' },
    allQuestions: { title: 'Questions Bank',       subtitle: 'Add and manage questions, answers and company tags' },
    companies:    { title: 'Companies',            subtitle: 'Add and manage company profiles' },
    aptitude:     { title: 'Aptitude Questions',   subtitle: 'Quantitative aptitude practice' },
    reasoning:    { title: 'Reasoning Questions',  subtitle: 'Logical reasoning practice' },
    generalQs:    { title: 'General Interview Qs', subtitle: 'HR & behavioral questions' },
    javaQs:       { title: 'Java Interview Qs',    subtitle: 'Core Java, OOP, Collections & more' },
    sqlQs:        { title: 'SQL Interview Qs',     subtitle: 'Joins, indexing, window functions & more' },
  }
  const { stats, users, sessions, weeklyActivity, monthlyRegistrations, recentActivity } = dashboardData
  const scopedQuestionSections = {
    aptitude:  { title: 'Aptitude Questions',          icon: 'calculator', allowedCategories: ['Quantitative Aptitude'], defaultCategory: 'Quantitative Aptitude' },
    reasoning: { title: 'Reasoning Questions',         icon: 'bulb',       allowedCategories: ['Logical Reasoning'], defaultCategory: 'Logical Reasoning' },
    generalQs: { title: 'General Interview Questions', icon: 'chat',       allowedCategories: ['HR & Behavioral', 'HR', 'Behavioral', 'General', 'Situational'], defaultCategory: 'HR & Behavioral' },
    javaQs:    { title: 'Java Interview Questions',    icon: 'coffee',     allowedCategories: ['Core Java', 'Java'], defaultCategory: 'Core Java' },
    sqlQs:     { title: 'SQL Interview Questions',     icon: 'database',   allowedCategories: ['SQL Database', 'SQL & Databases', 'SQL'], defaultCategory: 'SQL Database' },
  }

  // ─── Access Denied ────────────────────────────────────────────────────────────
  if (!isAuthorised) {
    return (
      <div className="admin-denied">
        <div className="admin-denied__icon"><Icon name="ban" size={40} /></div>
        <h1>You don’t have admin access</h1>
        <p>This area is only for users with the ADMIN role.</p>
        <button
          className="admin-denied__btn"
          id="admin-denied-go-home"
          onClick={() => onNavigate ? onNavigate('/') : (window.location.pathname = '/')}
        >
          <Icon name="arrowLeft" size={16} /> Back to Home
        </button>
      </div>
    )
  }

  return (
    <div className="admin-root">
      {sidebarOpen && (
        <div className="admin-sidebar-overlay" onClick={() => setSidebarOpen(false)} style={{ display: 'block' }} />
      )}

      {/* ── Sidebar ─────────────────────────────────────────────────────────── */}
      <aside className={`admin-sidebar${sidebarOpen ? ' open' : ''}`}>
        <div className="admin-sidebar__brand">
          <div className="admin-sidebar__logo"><Icon name="target" size={20} /></div>
          <div className="admin-sidebar__title">
            <span>PrepPilot</span>
            <span>Admin Console</span>
          </div>
        </div>

        <div className="admin-sidebar__badge">
          <div className="admin-sidebar__badge-dot" />
          <div className="admin-sidebar__badge-info">
            <span>{currentUser?.role || 'ADMIN'}</span>
            <span>{adminEmail}</span>
          </div>
        </div>

        <div className="admin-sidebar__nav">
          <div className="admin-sidebar__section-label">Main Menu</div>
          {NAV_ITEMS.filter((i) => i.group === 'main').map((item) => (
            <button
              key={item.id}
              id={`admin-nav-${item.id}`}
              className={`admin-nav-item${activeNav === item.id ? ' active' : ''}`}
              onClick={() => handleNav(item.id)}
            >
              <span className="admin-nav-item__icon"><Icon name={item.icon} size={18} /></span>
              {item.label}
              {(item.id === 'users' || item.id === 'interviews') && (
                <span className={`admin-nav-item__badge${item.badgeColor ? ' ' + item.badgeColor : ''}`}>
                  {item.id === 'users' ? users.length : sessions.length}
                </span>
              )}
            </button>
          ))}

          <div className="admin-sidebar__section-label" style={{ paddingTop: 18 }}>Content</div>
          {NAV_ITEMS.filter((i) => i.group === 'content').map((item) => (
            <button
              key={item.id}
              id={`admin-nav-${item.id}`}
              className={`admin-nav-item${activeNav === item.id ? ' active' : ''}`}
              onClick={() => handleNav(item.id)}
            >
              <span className="admin-nav-item__icon"><Icon name={item.icon} size={18} /></span>
              {item.label}
            </button>
          ))}
        </div>

        <div className="admin-sidebar__footer">
          <button
            id="admin-sidebar-back-btn"
            className="admin-sidebar__back"
            onClick={() => onNavigate ? onNavigate('/dashboard') : (window.location.pathname = '/dashboard')}
          >
            <Icon name="arrowLeft" size={16} /> Back to App
          </button>
        </div>
      </aside>

      {/* ── Main ────────────────────────────────────────────────────────────── */}
      <div className="admin-main">
        <div className="admin-topbar">
          <button className="admin-hamburger" id="admin-hamburger-btn" onClick={() => setSidebarOpen((o) => !o)} aria-label="Menu">
            <Icon name="menu" size={20} />
          </button>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div className="admin-topbar__title">{SECTION_LABELS[activeNav].title}</div>
            <div className="admin-topbar__subtitle">{SECTION_LABELS[activeNav].subtitle}</div>
          </div>
          <div className="admin-topbar__search">
            <span className="admin-topbar__search-icon"><Icon name="search" size={15} /></span>
            <input id="admin-topbar-search" type="text" placeholder="Quick search…" />
          </div>
          <div className="admin-topbar__actions">
            <button className="admin-topbar__add-btn" id="admin-topbar-add-question-btn" onClick={requestAddQuestion}>
              <Icon name="plus" size={16} /> <span>Add Question</span>
            </button>
            <div className="admin-topbar__icon-btn" id="admin-notif-btn" title="Notifications">
              <Icon name="bell" size={18} />
              <span className="admin-topbar__notif-dot" />
            </div>
            <button
              type="button"
              className={`admin-topbar__icon-btn${isRefreshing ? ' spin' : ''}`}
              id="admin-refresh-btn"
              title="Refresh data"
              onClick={refreshAllData}
              disabled={isRefreshing}
            >
              <Icon name="refresh" size={18} />
            </button>
            <div className="admin-topbar__avatar" id="admin-avatar" title={adminEmail}>
              {initials(adminName)}
            </div>
          </div>
        </div>

        <div className="admin-content" id="admin-content-area">
          {dataError && (
            <div className="admin-card" role="alert" style={{ padding: 16, marginBottom: 16, background: '#FFF3D6', borderColor: '#F3DC9F' }}>
              <strong>We couldn’t refresh your data.</strong> {hasLoaded ? 'Showing the last successful snapshot.' : dataError}
              {!hasLoaded && <button className="admin-card__action" style={{ marginLeft: 12 }} onClick={() => refreshDashboard()}>Retry</button>}
            </div>
          )}
          {activeNav === 'overview' && (
            <OverviewSection
              dashboardStats={stats}
              weeklyActivity={weeklyActivity}
              recentActivity={recentActivity}
              onAddQuestion={requestAddQuestion}
            />
          )}
          {activeNav === 'users'      && <UsersSection users={users} onRefresh={() => refreshDashboard(true)} adminEmail={adminEmail} showToast={showToast} />}
          {activeNav === 'interviews' && <InterviewsSection sessions={sessions} />}
          {activeNav === 'analytics'  && <AnalyticsSection monthlyRegistrations={monthlyRegistrations} stats={stats} />}
          {activeNav === 'reports'    && <ReportsSection users={users} sessions={sessions} />}
          {activeNav === 'settings'   && <AdminSettingsSection adminEmail={adminEmail} stats={stats} connected={hasLoaded && !dataError} />}
          {(activeNav === 'allQuestions' || scopedQuestionSections[activeNav]) && (
            <QuestionsBankSection
              showToast={showToast}
              refreshToken={refreshVersion}
              addRequest={addQuestionRequest}
              handledAddRequest={handledQuestionRequest}
              onAddRequestHandled={markQuestionRequestHandled}
              {...(scopedQuestionSections[activeNav] || {})}
            />
          )}
          {activeNav === 'companies' && <CompaniesSection showToast={showToast} refreshToken={refreshVersion} />}
        </div>
      </div>

      {toast && (
        <div className="admin-toast" id="admin-toast">
          <Icon name="checkCircle" size={18} /> {toast}
        </div>
      )}
    </div>
  )
}