import { sessionFetch } from './authService.js'
/**
 * services/resumeService.js
 * ─────────────────────────────────────────────────────────────────────────────
 * API service for /api/resume and /api/resume/analysis/* endpoints.
 */

import { API_BASE_URL } from '../config/apiConfig'

const BASE_URL = `${API_BASE_URL}/api/resume`
const TOKEN_KEY = 'jwt_token'

function getAuthHeaders(includeJson = true) {
  const token = localStorage.getItem(TOKEN_KEY)
  return {
    ...(includeJson ? { 'Content-Type': 'application/json' } : {}),
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
  }
}

async function handleResponse(res, fallbackMsg) {
  if (res.status === 401 || res.status === 403) {
    const data = await res.json().catch(() => ({}))
    const err = new Error(data.message || data.error || (res.status === 401 ? 'Session expired. Please log in again.' : 'Access denied.'))
    err.status = res.status
    throw err
  }

  if (res.status === 204) return null

  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    const err = new Error(data.message || data.error || `${fallbackMsg} (${res.status})`)
    err.status = res.status
    err.code = data.code
    throw err
  }
  return data
}

async function uploadResume(file) {
  const formData = new FormData()
  formData.append('file', file)

  const res = await sessionFetch(`${BASE_URL}/upload`, {
    method: 'POST',
    headers: getAuthHeaders(false),
    body: formData,
  })
  return handleResponse(res, 'Upload failed')
}

async function getResume() {
  const res = await sessionFetch(BASE_URL, {
    method: 'GET',
    headers: getAuthHeaders(true),
  })
  if (res.status === 404) return null
  return handleResponse(res, 'Failed to fetch resume')
}

async function listResumes() {
  const res = await sessionFetch(`${BASE_URL}/list`, {
    method: 'GET',
    headers: getAuthHeaders(true),
  })
  return handleResponse(res, 'Failed to fetch resumes')
}

async function openResume(resume) {
  const isPdf = resume.contentType === 'application/pdf'
  const preview = isPdf ? window.open('', '_blank') : null
  if (preview) preview.opener = null
  try {
    const res = await sessionFetch(`${BASE_URL}/${resume.resumeId}/content`, { headers: getAuthHeaders(false) })
    if (!res.ok) await handleResponse(res, 'Could not open resume')
    const file = new Blob([await res.arrayBuffer()], { type: isPdf ? 'application/pdf' : 'application/octet-stream' })
    const url = URL.createObjectURL(file)
    if (preview) {
      preview.location.replace(url)
    } else {
      const link = document.createElement('a')
      link.href = url
      link.download = resume.fileName || 'resume'
      link.click()
    }
    setTimeout(() => URL.revokeObjectURL(url), 60000)
  } catch (error) {
    preview?.close()
    throw error
  }
}

async function deleteResume() {
  const res = await sessionFetch(BASE_URL, {
    method: 'DELETE',
    headers: getAuthHeaders(false),
  })
  await handleResponse(res, 'Failed to delete resume')
  return true
}

async function deleteResumeById(resumeId) {
  const res = await sessionFetch(`${BASE_URL}/${resumeId}`, {
    method: 'DELETE',
    headers: getAuthHeaders(false),
  })
  await handleResponse(res, 'Failed to delete resume')
  return true
}

async function analyzeResume(payload) {
  const res = await sessionFetch(`${BASE_URL}/analyze`, {
    method: 'POST',
    headers: getAuthHeaders(true),
    body: JSON.stringify(payload),
  })
  return handleResponse(res, 'Resume analysis failed')
}

async function getAnalysis(analysisId) {
  const res = await sessionFetch(`${BASE_URL}/analysis/${analysisId}`, {
    method: 'GET',
    headers: getAuthHeaders(true),
  })
  return handleResponse(res, 'Failed to load analysis')
}

async function getAnalysisHistory(page = 0, size = 10) {
  const res = await sessionFetch(`${BASE_URL}/analysis/history?page=${page}&size=${size}`, {
    method: 'GET',
    headers: getAuthHeaders(true),
  })
  return handleResponse(res, 'Failed to load analysis history')
}

async function deleteAnalysis(analysisId) {
  const res = await sessionFetch(`${BASE_URL}/analysis/${analysisId}`, {
    method: 'DELETE',
    headers: getAuthHeaders(false),
  })
  await handleResponse(res, 'Failed to delete analysis')
  return true
}

async function compareAnalyses(previousAnalysisId, currentAnalysisId) {
  const res = await sessionFetch(`${BASE_URL}/analysis/compare`, {
    method: 'POST',
    headers: getAuthHeaders(true),
    body: JSON.stringify({ previousAnalysisId, currentAnalysisId }),
  })
  return handleResponse(res, 'Failed to compare analyses')
}

async function rewriteBullet(payload) {
  const res = await sessionFetch(`${BASE_URL}/analysis/rewrite`, {
    method: 'POST',
    headers: getAuthHeaders(true),
    body: JSON.stringify(payload),
  })
  return handleResponse(res, 'Failed to rewrite bullet point')
}

const resumeService = {
  uploadResume,
  getResume,
  listResumes,
  openResume,
  deleteResume,
  deleteResumeById,
  analyzeResume,
  getAnalysis,
  getAnalysisHistory,
  deleteAnalysis,
  compareAnalyses,
  rewriteBullet,
}

export default resumeService
