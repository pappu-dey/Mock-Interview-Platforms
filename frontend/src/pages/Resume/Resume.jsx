import React, { useState, useEffect, useRef } from 'react'
import resumeService from '../../services/resumeService'
import './Resume.css'

const MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024 // 5 MB

function getScoreColor(score) {
  if (score >= 80) return '#10B981'
  if (score >= 65) return '#3B82F6'
  if (score >= 50) return '#F59E0B'
  return '#EF4444'
}

function formatBytes(bytes) {
  if (!bytes && bytes !== 0) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

function formatDate(dt) {
  if (!dt) return '—'
  try {
    return new Date(dt).toLocaleDateString(undefined, {
      year: 'numeric',
      month: 'short',
      day: 'numeric',
    })
  } catch {
    return String(dt)
  }
}

export default function Resume({ onNavigate }) {
  const [resumes, setResumes] = useState([])
  const [selectedResumeId, setSelectedResumeId] = useState('')
  const [inputMode, setInputMode] = useState('saved') // 'saved' | 'paste'
  const [resumeText, setResumeText] = useState('')
  const [uploading, setUploading] = useState(false)

  // Analysis configuration
  const [analysisMode, setAnalysisMode] = useState('GENERAL') // 'GENERAL' | 'JOB_SPECIFIC'
  const [candidateLevel, setCandidateLevel] = useState('FRESHER')
  const [targetRole, setTargetRole] = useState('Software Developer')
  const [companyName, setCompanyName] = useState('')
  const [jobDescription, setJobDescription] = useState('')
  const [aiConsent, setAiConsent] = useState(true)

  // Execution state
  const [analyzing, setAnalyzing] = useState(false)
  const [activeStageIndex, setActiveStageIndex] = useState(0)
  const [errorMsg, setErrorMsg] = useState('')
  const [infoMsg, setInfoMsg] = useState('')

  // Report & tabs
  const [report, setReport] = useState(null)
  const [activeTab, setActiveTab] = useState('overview')
  const [copiedIndex, setCopiedIndex] = useState(null)

  // Bullet rewriter
  const [customBullet, setCustomBullet] = useState('')
  const [customSection, setCustomSection] = useState('PROJECTS')
  const [rewriting, setRewriting] = useState(false)
  const [customRewrite, setCustomRewrite] = useState(null)

  // History & Comparison
  const [history, setHistory] = useState([])
  const [historyPage, setHistoryPage] = useState(0)
  const [historyTotalPages, setHistoryTotalPages] = useState(0)
  const [loadingHistory, setLoadingHistory] = useState(false)
  const [compareIds, setCompareIds] = useState([])
  const [comparison, setComparison] = useState(null)
  const [comparing, setComparing] = useState(false)

  const fileInputRef = useRef(null)
  const isAuthed = Boolean(localStorage.getItem('jwt_token'))

  const STAGES = [
    'Validating resume',
    'Extracting resume content',
    'Analyzing skills and formatting',
    aiConsent ? 'Running AI analysis' : 'Running local rule-based checks',
    'Calculating ATS score',
    'Preparing report',
  ]

  useEffect(() => {
    if (!isAuthed) return
    loadResumes()
    loadHistory(0)
  }, [isAuthed])

  const loadResumes = async () => {
    try {
      const list = await resumeService.listResumes()
      const items = Array.isArray(list) ? list : []
      setResumes(items)
      if (items.length > 0 && !selectedResumeId) {
        setSelectedResumeId(String(items[0].resumeId))
      } else if (items.length === 0) {
        setInputMode('paste')
      }
    } catch {
      // Handled gracefully
    }
  }

  const loadHistory = async (page = 0) => {
    setLoadingHistory(true)
    try {
      const data = await resumeService.getAnalysisHistory(page, 8)
      setHistory(data?.content || [])
      setHistoryPage(data?.number ?? page)
      setHistoryTotalPages(data?.totalPages ?? 0)
    } catch {
      setHistory([])
    } finally {
      setLoadingHistory(false)
    }
  }

  const handleUploadFile = async (file) => {
    if (!file) return
    setErrorMsg('')
    setInfoMsg('')

    const ext = file.name.split('.').pop()?.toLowerCase()
    if (!['pdf', 'docx'].includes(ext)) {
      setErrorMsg('Unsupported file format. Please upload a text-based PDF or DOCX file.')
      return
    }
    if (file.size === 0) {
      setErrorMsg('The selected file is empty.')
      return
    }
    if (file.size > MAX_FILE_SIZE_BYTES) {
      setErrorMsg('File exceeds the 5 MB size limit. Please upload a smaller resume.')
      return
    }

    setUploading(true)
    try {
      const uploaded = await resumeService.uploadResume(file)
      setInfoMsg(`Uploaded "${uploaded.fileName || file.name}" successfully.`)
      await loadResumes()
      setSelectedResumeId(String(uploaded.resumeId))
      setInputMode('saved')
    } catch (err) {
      setErrorMsg(err.message || 'Resume upload failed.')
    } finally {
      setUploading(false)
      if (fileInputRef.current) fileInputRef.current.value = ''
    }
  }

  const handleAnalyze = async (forceRefresh = false) => {
    if (analyzing) return
    setErrorMsg('')
    setInfoMsg('')
    setComparison(null)

    if (!isAuthed) {
      setErrorMsg('Please log in to analyze and save your ATS resume reports.')
      return
    }

    if (inputMode === 'saved' && !selectedResumeId) {
      setErrorMsg('Please upload or select a resume first, or switch to Paste Text.')
      return
    }
    if (inputMode === 'paste' && resumeText.trim().length < 40) {
      setErrorMsg('Please paste at least 40 characters of resume content.')
      return
    }
    if (analysisMode === 'JOB_SPECIFIC' && !jobDescription.trim()) {
      setErrorMsg('Please provide the complete job description for Job Description Analysis.')
      return
    }

    setAnalyzing(true)
    setActiveStageIndex(0)

    // Advance UI indicator only as an active-step indicator (not claiming completion)
    const stageTimer = setInterval(() => {
      setActiveStageIndex((prev) => (prev < STAGES.length - 1 ? prev + 1 : prev))
    }, 1100)

    try {
      const payload = {
        resumeId: inputMode === 'saved' ? Number(selectedResumeId) : null,
        resumeText: inputMode === 'paste' ? resumeText : null,
        resumeName: inputMode === 'paste' ? 'Pasted Resume' : undefined,
        analysisMode,
        candidateLevel,
        targetRole: targetRole.trim() || 'Software Developer',
        companyName: companyName.trim() || null,
        jobDescription: analysisMode === 'JOB_SPECIFIC' ? jobDescription : null,
        aiConsent,
        forceRefresh,
      }

      const data = await resumeService.analyzeResume(payload)
      setReport(data)
      setActiveTab('overview')
      await loadHistory(0)
    } catch (err) {
      setErrorMsg(err.message || 'ATS analysis failed. Please try again.')
    } finally {
      clearInterval(stageTimer)
      setAnalyzing(false)
    }
  }

  const handleViewReport = async (id) => {
    setErrorMsg('')
    try {
      const data = await resumeService.getAnalysis(id)
      setReport(data)
      setActiveTab('overview')
      window.scrollTo({ top: 0, behavior: 'smooth' })
    } catch (err) {
      setErrorMsg(err.message || 'Could not load saved report.')
    }
  }

  const handleDeleteReport = async (id) => {
    try {
      await resumeService.deleteAnalysis(id)
      if (report?.id === id) setReport(null)
      setCompareIds((prev) => prev.filter((x) => x !== id))
      await loadHistory(historyPage)
    } catch (err) {
      setErrorMsg(err.message || 'Could not delete report.')
    }
  }

  const toggleCompareSelection = (id) => {
    setCompareIds((prev) => {
      if (prev.includes(id)) return prev.filter((x) => x !== id)
      if (prev.length >= 2) return [prev[1], id]
      return [...prev, id]
    })
  }

  const handleCompare = async () => {
    if (compareIds.length !== 2) return
    setComparing(true)
    setErrorMsg('')
    try {
      const prevId = Math.min(compareIds[0], compareIds[1])
      const currId = Math.max(compareIds[0], compareIds[1])
      const res = await resumeService.compareAnalyses(prevId, currId)
      setComparison(res)
    } catch (err) {
      setErrorMsg(err.message || 'Could not compare selected reports.')
    } finally {
      setComparing(false)
    }
  }

  const handleRewriteCustomBullet = async () => {
    if (!customBullet.trim()) return
    setRewriting(true)
    setErrorMsg('')
    try {
      const res = await resumeService.rewriteBullet({
        analysisId: report?.id || null,
        section: customSection,
        originalBullet: customBullet,
        targetRole: report?.targetRole || targetRole,
      })
      setCustomRewrite(res)
    } catch (err) {
      setErrorMsg(err.message || 'Bullet rewrite failed.')
    } finally {
      setRewriting(false)
    }
  }

  const copyText = (text, idx) => {
    navigator.clipboard.writeText(text)
    setCopiedIndex(idx)
    setTimeout(() => setCopiedIndex(null), 1800)
  }

  const selectedResume = resumes.find((r) => String(r.resumeId) === String(selectedResumeId))

  const availableTabs = [
    { id: 'overview', label: 'Overview' },
    { id: 'skills', label: 'Skills Analysis' },
    { id: 'formatting', label: `ATS Formatting (${report?.formattingIssues?.length || 0})` },
    { id: 'content', label: 'Content & Grammar' },
    ...(report?.analysisMode === 'JOB_SPECIFIC' ? [{ id: 'jobMatch', label: 'Job Match & Eligibility' }] : []),
    { id: 'recommendations', label: `Recommendations (${report?.recommendations?.length || 0})` },
    { id: 'improvement', label: 'Resume Improvement' },
    { id: 'history', label: `History (${history.length})` },
  ]

  return (
    <div className="ats-page">
      <div className="ats-container">
        {/* Header */}
        <header className="ats-compact-header">
          <div className="ats-header-left">
            <div className="ats-icon-badge">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
                <polyline points="14 2 14 8 20 8" />
                <line x1="16" y1="13" x2="8" y2="13" />
                <line x1="16" y1="17" x2="8" y2="17" />
              </svg>
            </div>
            <div>
              <div className="ats-title-row">
                <h1 className="ats-title">ATS Resume Analysis System</h1>
                <span className="ats-ai-tag">Hybrid Rule + AI Engine</span>
              </div>
              <p className="ats-subtitle">
                Deterministic ATS scoring, skill normalization, formatting checks, and evidence-backed Gemini insights.
              </p>
            </div>
          </div>
          {onNavigate && (
            <button type="button" className="ats-btn-secondary" onClick={() => onNavigate('/dashboard')}>
              ← Dashboard
            </button>
          )}
        </header>

        {errorMsg && (
          <div className="ats-alert ats-alert-error" role="alert">
            <span>{errorMsg}</span>
          </div>
        )}
        {infoMsg && (
          <div className="ats-alert ats-alert-info" role="status">
            <span>{infoMsg}</span>
          </div>
        )}

        {/* Section A & B: Resume Selection + Configuration */}
        <section className="ats-config-grid">
          {/* Section A: Resume Selection */}
          <div className="ats-card">
            <div className="ats-card-header">
              <h2>1. Select or Upload Resume</h2>
              <div className="ats-pill-switch">
                <button
                  type="button"
                  className={inputMode === 'saved' ? 'active' : ''}
                  onClick={() => setInputMode('saved')}
                >
                  Uploaded Resumes ({resumes.length})
                </button>
                <button
                  type="button"
                  className={inputMode === 'paste' ? 'active' : ''}
                  onClick={() => setInputMode('paste')}
                >
                  Paste Text
                </button>
              </div>
            </div>

            {inputMode === 'saved' ? (
              <div className="ats-resume-select-box">
                <div className="ats-upload-row">
                  <input
                    ref={fileInputRef}
                    type="file"
                    accept=".pdf,.docx"
                    style={{ display: 'none' }}
                    onChange={(e) => handleUploadFile(e.target.files?.[0])}
                  />
                  <button
                    type="button"
                    className="ats-btn-primary"
                    disabled={uploading}
                    onClick={() => fileInputRef.current?.click()}
                  >
                    {uploading ? 'Uploading & Validating…' : '+ Upload New Resume (PDF / DOCX)'}
                  </button>
                  <span className="ats-muted-note">Max 5 MB · Text-based PDF or DOCX</span>
                </div>

                {resumes.length > 0 ? (
                  <>
                    <label className="ats-field-label" htmlFor="saved-resume-select">
                      Choose Existing Resume
                    </label>
                    <select
                      id="saved-resume-select"
                      className="ats-input"
                      value={selectedResumeId}
                      onChange={(e) => setSelectedResumeId(e.target.value)}
                    >
                      {resumes.map((r) => (
                        <option key={r.resumeId} value={r.resumeId}>
                          {r.fileName || `Resume #${r.resumeId}`} — {formatDate(r.uploadDate)} ({formatBytes(r.fileSize)})
                        </option>
                      ))}
                    </select>

                    {selectedResume && (
                      <div className="ats-selected-meta">
                        <div>
                          <strong>{selectedResume.fileName || `Resume #${selectedResume.resumeId}`}</strong>
                          <div className="ats-muted-note">
                            Uploaded: {formatDate(selectedResume.uploadDate)} · Size: {formatBytes(selectedResume.fileSize)}
                          </div>
                        </div>
                        {selectedResume.resumeUrl && (
                          <a
                            href={selectedResume.resumeUrl}
                            target="_blank"
                            rel="noreferrer"
                            className="ats-btn-secondary"
                          >
                            Preview File ↗
                          </a>
                        )}
                      </div>
                    )}
                  </>
                ) : (
                  <p className="ats-muted-note">
                    No uploaded resumes yet. Upload a PDF/DOCX above or switch to Paste Text.
                  </p>
                )}
              </div>
            ) : (
              <div className="ats-paste-box">
                <textarea
                  className="ats-textarea"
                  rows={8}
                  value={resumeText}
                  onChange={(e) => setResumeText(e.target.value)}
                  placeholder="Paste your plain resume text here (minimum 40 characters)..."
                />
                <div className="ats-char-count">{resumeText.length} characters</div>
              </div>
            )}
          </div>

          {/* Section B: Analysis Configuration */}
          <div className="ats-card">
            <div className="ats-card-header">
              <h2>2. Analysis Configuration</h2>
            </div>

            <div className="ats-mode-cards">
              <button
                type="button"
                className={`ats-mode-card ${analysisMode === 'GENERAL' ? 'active' : ''}`}
                onClick={() => setAnalysisMode('GENERAL')}
              >
                <strong>General ATS Analysis</strong>
                <span>Parseability, sections, skills & formatting quality</span>
              </button>
              <button
                type="button"
                className={`ats-mode-card ${analysisMode === 'JOB_SPECIFIC' ? 'active' : ''}`}
                onClick={() => setAnalysisMode('JOB_SPECIFIC')}
              >
                <strong>Job Description Analysis</strong>
                <span>Match skills, projects & eligibility against a JD</span>
              </button>
            </div>

            <div className="ats-form-row">
              <div>
                <label className="ats-field-label">Experience Level</label>
                <select
                  className="ats-input"
                  value={candidateLevel}
                  onChange={(e) => setCandidateLevel(e.target.value)}
                >
                  <option value="STUDENT">Student</option>
                  <option value="FRESHER">Fresher</option>
                  <option value="ENTRY_LEVEL">Entry-level</option>
                  <option value="EXPERIENCED">Experienced</option>
                </select>
              </div>
              <div>
                <label className="ats-field-label">Target Job Role</label>
                <input
                  type="text"
                  className="ats-input"
                  value={targetRole}
                  onChange={(e) => setTargetRole(e.target.value)}
                  placeholder="e.g., Java Backend Developer"
                />
              </div>
            </div>

            {analysisMode === 'JOB_SPECIFIC' && (
              <>
                <div style={{ marginTop: '0.75rem' }}>
                  <label className="ats-field-label">Company Name (Optional)</label>
                  <input
                    type="text"
                    className="ats-input"
                    value={companyName}
                    onChange={(e) => setCompanyName(e.target.value)}
                    placeholder="e.g., TCS, Infosys, Amazon"
                  />
                </div>
                <div style={{ marginTop: '0.75rem' }}>
                  <label className="ats-field-label">Complete Job Description *</label>
                  <textarea
                    className="ats-textarea"
                    rows={5}
                    value={jobDescription}
                    onChange={(e) => setJobDescription(e.target.value)}
                    placeholder="Paste the full job description including required skills, preferred skills, and qualifications..."
                  />
                  <div className="ats-char-count">{jobDescription.length} characters</div>
                </div>
              </>
            )}

            <label className="ats-consent-box">
              <input
                type="checkbox"
                checked={aiConsent}
                onChange={(e) => setAiConsent(e.target.checked)}
              />
              <span>
                <strong>Enable Gemini AI semantic analysis</strong> — Sanitized resume text (personal email, phone, and IDs redacted) is sent to Gemini for semantic skill matching, grammar review, and bullet rewrites. Uncheck for local rule-based analysis only.
              </span>
            </label>

            <div className="ats-action-bar">
              <button
                type="button"
                className="ats-btn-primary ats-btn-lg"
                disabled={analyzing || uploading}
                onClick={() => handleAnalyze(false)}
              >
                {analyzing ? 'Analyzing Resume…' : 'Analyze Resume'}
              </button>
              {report && (
                <button
                  type="button"
                  className="ats-btn-secondary"
                  disabled={analyzing}
                  onClick={() => handleAnalyze(true)}
                >
                  Re-run Fresh Analysis
                </button>
              )}
            </div>
          </div>
        </section>

        {/* Section C: Honest Analysis Progress */}
        {analyzing && (
          <section className="ats-card ats-progress-card">
            <h3>Processing Resume Analysis</h3>
            <div className="ats-stages-list">
              {STAGES.map((stage, idx) => (
                <div
                  key={stage}
                  className={`ats-stage-item ${idx === activeStageIndex ? 'current' : idx < activeStageIndex ? 'started' : ''}`}
                >
                  <span className="ats-stage-dot" />
                  <span>{stage}</span>
                </div>
              ))}
            </div>
          </section>
        )}

        {/* Section D: Results Dashboard */}
        {report && !analyzing && (
          <section className="ats-results-wrap">
            <div className="ats-card ats-score-hero">
              <div className="ats-score-ring-wrap">
                <svg viewBox="0 0 120 120" className="ats-score-svg">
                  <circle cx="60" cy="60" r="52" className="ats-ring-bg" />
                  <circle
                    cx="60"
                    cy="60"
                    r="52"
                    className="ats-ring-fg"
                    style={{
                      stroke: getScoreColor(report.atsScore || 0),
                      strokeDasharray: `${((report.atsScore || 0) / 100) * 326.7} 326.7`,
                    }}
                  />
                </svg>
                <div className="ats-score-center">
                  <span className="ats-score-num">{Math.round(report.atsScore || 0)}</span>
                  <span className="ats-score-denom">/ 100</span>
                </div>
              </div>

              <div className="ats-score-meta">
                <div className="ats-badges-row">
                  <span className="ats-badge ats-badge-primary">{report.scoreClassification}</span>
                  <span className="ats-badge">{report.analysisMode === 'JOB_SPECIFIC' ? 'Job Description Match' : 'General ATS'}</span>
                  <span className={`ats-badge ${report.status === 'PARTIAL' ? 'ats-badge-warn' : 'ats-badge-ok'}`}>
                    {report.status === 'PARTIAL' ? 'Partial (Rule-Based Fallback)' : report.aiUsed ? 'Complete (Rule + AI)' : 'Complete (Rule-Based)'}
                  </span>
                  {report.cached && <span className="ats-badge">Cached Result</span>}
                </div>
                <h2>{report.resumeName} — {report.targetRole}</h2>
                <p className="ats-summary-text">{report.summary}</p>
                <div className="ats-muted-note">
                  Analyzed: {formatDate(report.createdAt)} · Scoring v{report.scoringVersion} · Engine: {report.modelVersion}
                </div>
                <div className="ats-disclaimer-box">{report.disclaimer}</div>
              </div>
            </div>

            {/* Category Breakdown Bars */}
            <div className="ats-card">
              <h3>Score Breakdown</h3>
              <div className="ats-breakdown-grid">
                {(report.scoreBreakdown || []).map((cat) => {
                  const pct = cat.maxScore > 0 ? (cat.earnedScore / cat.maxScore) * 100 : 0
                  return (
                    <div key={cat.category} className="ats-cat-card">
                      <div className="ats-cat-top">
                        <strong>{cat.category}</strong>
                        <span>
                          {cat.evaluated ? `${cat.earnedScore} / ${cat.maxScore}` : 'Not Applicable'}
                        </span>
                      </div>
                      <div className="ats-bar-track">
                        <div
                          className="ats-bar-fill"
                          style={{
                            width: `${cat.evaluated ? pct : 0}%`,
                            backgroundColor: cat.evaluated ? getScoreColor(pct) : '#9CA3AF',
                          }}
                        />
                      </div>
                      <p className="ats-cat-exp">{cat.explanation}</p>
                    </div>
                  )
                })}
              </div>
            </div>

            {/* Tabs */}
            <div className="ats-tabs">
              {availableTabs.map((t) => (
                <button
                  key={t.id}
                  type="button"
                  className={`ats-tab-btn ${activeTab === t.id ? 'active' : ''}`}
                  onClick={() => setActiveTab(t.id)}
                >
                  {t.label}
                </button>
              ))}
            </div>

            {/* Tab Content */}
            {activeTab === 'overview' && (
              <div className="ats-tab-grid">
                <div className="ats-card">
                  <h3>Strengths</h3>
                  <ul className="ats-list">
                    {(report.strengths || []).map((s, i) => <li key={i}>✅ {s}</li>)}
                  </ul>
                  {report.parsedResume && (
                    <div className="ats-parsed-pills">
                      <span>Pages: {report.parsedResume.pageCount}</span>
                      <span>Words: {report.parsedResume.wordCount}</span>
                      <span>Email: {report.parsedResume.hasEmail ? 'Yes' : 'No'}</span>
                      <span>Phone: {report.parsedResume.hasPhone ? 'Yes' : 'No'}</span>
                      <span>Sections: {(report.parsedResume.detectedSections || []).join(', ') || 'None'}</span>
                    </div>
                  )}
                </div>

                <div className="ats-card">
                  <h3>Areas to Improve & Notes</h3>
                  <ul className="ats-list">
                    {(report.weaknesses || []).map((w, i) => <li key={i}>⚠️ {w}</li>)}
                    {(report.uncertainties || []).map((u, i) => <li key={`u-${i}`} className="ats-muted-note">ℹ️ {u}</li>)}
                  </ul>
                </div>

                {(report.integrationActions || []).length > 0 && (
                  <div className="ats-card ats-full-span">
                    <h3>Recommended Next Steps in PrepPilot</h3>
                    <div className="ats-actions-grid">
                      {report.integrationActions.map((act, idx) => (
                        <div key={idx} className="ats-next-card">
                          <strong>{act.title}</strong>
                          <p>{act.description}</p>
                          {onNavigate && (
                            <button
                              type="button"
                              className="ats-btn-secondary"
                              onClick={() => onNavigate(act.route)}
                            >
                              Open Module →
                            </button>
                          )}
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            )}

            {activeTab === 'skills' && report.skillAnalysis && (
              <div className="ats-card">
                <h3>Skills Analysis</h3>
                {report.analysisMode === 'JOB_SPECIFIC' && (
                  <div className="ats-skill-stats">
                    <span>Required Match: <strong>{report.skillAnalysis.requiredSkillMatchPercentage}%</strong></span>
                    <span>Preferred Match: <strong>{report.skillAnalysis.preferredSkillMatchPercentage}%</strong></span>
                    <span>Overall Match: <strong>{report.skillAnalysis.overallSkillMatchPercentage}%</strong></span>
                  </div>
                )}

                {report.analysisMode === 'JOB_SPECIFIC' && (
                  <div className="ats-skill-groups">
                    <SkillMatchGroup title="Matched Required Skills" items={report.skillAnalysis.matchedRequiredSkills} badgeClass="green" label="Matched" />
                    <SkillMatchGroup title="Matched Preferred Skills" items={report.skillAnalysis.matchedPreferredSkills} badgeClass="green" label="Matched" />
                    <SkillMatchGroup title="Partially Matched Skills" items={report.skillAnalysis.partiallyMatchedSkills} badgeClass="amber" label="Partial Match" />
                    <MissingSkillGroup title="Missing Required Skills" items={report.skillAnalysis.missingRequiredSkills} badgeClass="red" label="Not Found" />
                    <MissingSkillGroup title="Missing Preferred Skills" items={report.skillAnalysis.missingPreferredSkills} badgeClass="gray" label="Not Found" />
                  </div>
                )}

                <h4 style={{ marginTop: '1.25rem' }}>Extracted & Normalized Resume Skills ({report.skillAnalysis.extractedSkills?.length || 0})</h4>
                <div className="ats-extracted-grid">
                  {(report.skillAnalysis.extractedSkills || []).map((s, idx) => (
                    <div key={idx} className="ats-skill-chip-card">
                      <div className="ats-skill-chip-top">
                        <strong>{s.canonicalName}</strong>
                        <span className="ats-badge">{s.category}</span>
                      </div>
                      <div className="ats-muted-note">Section: {s.section}</div>
                      {s.evidence && <div className="ats-evidence">“{s.evidence}”</div>}
                    </div>
                  ))}
                </div>
              </div>
            )}

            {activeTab === 'formatting' && (
              <div className="ats-card">
                <h3>ATS Formatting & Parseability Checks</h3>
                {(report.formattingIssues || []).length === 0 ? (
                  <p>No formatting or parseability issues detected.</p>
                ) : (
                  <div className="ats-issues-list">
                    {report.formattingIssues.map((iss) => (
                      <div key={iss.issueId} className={`ats-issue-item sev-${iss.severity?.toLowerCase()}`}>
                        <div className="ats-issue-top">
                          <strong>{iss.title}</strong>
                          <span className="ats-badge">{iss.severity}</span>
                          {iss.compatibilityRisk && <span className="ats-badge">Compatibility Risk</span>}
                        </div>
                        <p>{iss.description}</p>
                        <div className="ats-muted-note">Evidence: {iss.evidence}</div>
                        <div className="ats-fix-line"><strong>Fix:</strong> {iss.recommendation}</div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}

            {activeTab === 'content' && (
              <div className="ats-card">
                <h3>Content Quality, Grammar & Section Insights</h3>
                {report.contentEvaluation && (
                  <div className="ats-skill-stats">
                    <span>Clarity: <strong>{report.contentEvaluation.clarity}</strong></span>
                    <span>Specificity: <strong>{report.contentEvaluation.specificity}</strong></span>
                    <span>Action Orientation: <strong>{report.contentEvaluation.actionOrientation}</strong></span>
                    <span>Achievements: <strong>{report.contentEvaluation.achievementEvidence}</strong></span>
                  </div>
                )}

                {(report.grammarIssues || []).length > 0 && (
                  <div style={{ marginTop: '1rem' }}>
                    <h4>Grammar & Readability Suggestions</h4>
                    {report.grammarIssues.map((g, i) => (
                      <div key={i} className="ats-issue-item">
                        <div><strong>Original:</strong> {g.originalText}</div>
                        <div><strong>Suggested:</strong> {g.correctedText}</div>
                        <div className="ats-muted-note">{g.explanation}</div>
                      </div>
                    ))}
                  </div>
                )}

                {(report.projectAnalysis || []).length > 0 && (
                  <div style={{ marginTop: '1rem' }}>
                    <h4>Project Relevance</h4>
                    {report.projectAnalysis.map((p, i) => (
                      <div key={i} className="ats-issue-item">
                        <strong>{p.projectName}</strong> <span className="ats-badge">Relevance: {p.relevance}</span>
                        {(p.improvements || []).length > 0 && (
                          <div className="ats-muted-note">Improvements: {p.improvements.join('; ')}</div>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}

            {activeTab === 'jobMatch' && (
              <div className="ats-card">
                <h3>Eligibility & Job Match</h3>
                <p className="ats-muted-note">Eligibility checks are evaluated separately from your ATS score.</p>
                <div className="ats-issues-list">
                  {(report.eligibilityChecks || []).map((chk, idx) => (
                    <div key={idx} className="ats-issue-item">
                      <div className="ats-issue-top">
                        <strong>{chk.requirement}</strong>
                        <span className="ats-badge">{chk.label}</span>
                      </div>
                      <p>{chk.details}</p>
                    </div>
                  ))}
                </div>
                {(report.eligibilityConcerns || []).length > 0 && (
                  <div style={{ marginTop: '1rem' }}>
                    <h4>Mandatory Eligibility Concerns</h4>
                    <ul className="ats-list">
                      {report.eligibilityConcerns.map((c, i) => <li key={i}>⚠️ {c}</li>)}
                    </ul>
                  </div>
                )}
              </div>
            )}

            {activeTab === 'recommendations' && (
              <div className="ats-card">
                <h3>Prioritized Recommendations</h3>
                {(report.recommendations || []).length === 0 ? (
                  <p>No additional recommendations at this time.</p>
                ) : (
                  <div className="ats-issues-list">
                    {report.recommendations.map((rec, idx) => (
                      <div key={idx} className="ats-issue-item">
                        <div className="ats-issue-top">
                          <strong>{rec.title}</strong>
                          <span className="ats-badge">{rec.priority}</span>
                          <span className="ats-badge">{rec.affectedScoreCategory}</span>
                        </div>
                        <p><strong>Issue:</strong> {rec.issue}</p>
                        <p><strong>Why it matters:</strong> {rec.whyItMatters}</p>
                        <p className="ats-muted-note"><strong>Evidence:</strong> {rec.evidence}</p>
                        <p className="ats-fix-line"><strong>How to fix:</strong> {rec.howToFix}</p>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}

            {activeTab === 'improvement' && (
              <div className="ats-card">
                <h3>Resume Bullet Improvement</h3>
                <p className="ats-muted-note">
                  Your uploaded resume file is never modified automatically. Copy improved bullets manually after verifying all facts and metrics.
                </p>

                <div className="ats-rewrite-tool">
                  <h4>Rewrite a Custom Bullet Point</h4>
                  <div className="ats-form-row">
                    <select className="ats-input" value={customSection} onChange={(e) => setCustomSection(e.target.value)}>
                      <option value="PROJECTS">Projects</option>
                      <option value="EXPERIENCE">Work Experience</option>
                      <option value="INTERNSHIPS">Internships</option>
                    </select>
                    <button type="button" className="ats-btn-primary" disabled={rewriting || !customBullet.trim()} onClick={handleRewriteCustomBullet}>
                      {rewriting ? 'Rewriting…' : 'Rewrite Bullet'}
                    </button>
                  </div>
                  <textarea
                    className="ats-textarea"
                    rows={3}
                    value={customBullet}
                    onChange={(e) => setCustomBullet(e.target.value)}
                    placeholder="Paste a resume bullet point to improve..."
                  />
                  {customRewrite && (
                    <div className="ats-bullet-pair">
                      <div>
                        <span className="ats-badge">Original</span>
                        <p>{customRewrite.originalText}</p>
                      </div>
                      <div>
                        <span className="ats-badge ats-badge-ok">Improved</span>
                        <p>{customRewrite.improvedText}</p>
                        <div className="ats-muted-note">{customRewrite.reason}</div>
                        {customRewrite.needsMetrics && (
                          <div className="ats-badge ats-badge-warn">Add real measurable metrics before using</div>
                        )}
                        <button type="button" className="ats-btn-secondary" onClick={() => copyText(customRewrite.improvedText, 'custom')}>
                          {copiedIndex === 'custom' ? 'Copied ✓' : 'Copy Improved'}
                        </button>
                      </div>
                    </div>
                  )}
                </div>

                {(report.rewrittenBullets || []).map((b, idx) => (
                  <div key={idx} className="ats-bullet-pair">
                    <div>
                      <span className="ats-badge">Original ({b.section})</span>
                      <p>{b.originalText}</p>
                    </div>
                    <div>
                      <span className="ats-badge ats-badge-ok">Improved</span>
                      <p>{b.improvedText}</p>
                      <div className="ats-muted-note">{b.reason}</div>
                      {b.needsMetrics && (
                        <div className="ats-badge ats-badge-warn">Needs real metrics from your actual work</div>
                      )}
                      <button type="button" className="ats-btn-secondary" onClick={() => copyText(b.improvedText, idx)}>
                        {copiedIndex === idx ? 'Copied ✓' : 'Copy Improved'}
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}

            {activeTab === 'history' && (
              <AnalysisHistoryPanel
                history={history}
                loading={loadingHistory}
                page={historyPage}
                totalPages={historyTotalPages}
                compareIds={compareIds}
                comparison={comparison}
                comparing={comparing}
                onPageChange={loadHistory}
                onView={handleViewReport}
                onDelete={handleDeleteReport}
                onToggleCompare={toggleCompareSelection}
                onCompare={handleCompare}
              />
            )}
          </section>
        )}

        {/* Show history even before running a new analysis */}
        {!report && isAuthed && history.length > 0 && !analyzing && (
          <AnalysisHistoryPanel
            history={history}
            loading={loadingHistory}
            page={historyPage}
            totalPages={historyTotalPages}
            compareIds={compareIds}
            comparison={comparison}
            comparing={comparing}
            onPageChange={loadHistory}
            onView={handleViewReport}
            onDelete={handleDeleteReport}
            onToggleCompare={toggleCompareSelection}
            onCompare={handleCompare}
          />
        )}
      </div>
    </div>
  )
}

function SkillMatchGroup({ title, items, badgeClass, label }) {
  if (!items || items.length === 0) return null
  return (
    <div className="ats-skill-group">
      <h4>{title} ({items.length})</h4>
      <div className="ats-extracted-grid">
        {items.map((item, i) => (
          <div key={i} className="ats-skill-chip-card">
            <div className="ats-skill-chip-top">
              <strong>{item.requiredSkill}</strong>
              <span className={`ats-status-pill ${badgeClass}`}>{label}</span>
            </div>
            <div className="ats-muted-note">{item.reason}</div>
            {item.evidence && <div className="ats-evidence">“{item.evidence}”</div>}
          </div>
        ))}
      </div>
    </div>
  )
}

function MissingSkillGroup({ title, items, badgeClass, label }) {
  if (!items || items.length === 0) return null
  return (
    <div className="ats-skill-group">
      <h4>{title} ({items.length})</h4>
      <div className="ats-extracted-grid">
        {items.map((item, i) => (
          <div key={i} className="ats-skill-chip-card">
            <div className="ats-skill-chip-top">
              <strong>{item.skill}</strong>
              <span className={`ats-status-pill ${badgeClass}`}>{label}</span>
            </div>
            <div className="ats-muted-note">{item.recommendation}</div>
          </div>
        ))}
      </div>
    </div>
  )
}

function AnalysisHistoryPanel({
  history,
  loading,
  page,
  totalPages,
  compareIds,
  comparison,
  comparing,
  onPageChange,
  onView,
  onDelete,
  onToggleCompare,
  onCompare,
}) {
  return (
    <div className="ats-card">
      <div className="ats-card-header">
        <h3>Analysis History</h3>
        <button
          type="button"
          className="ats-btn-primary"
          disabled={compareIds.length !== 2 || comparing}
          onClick={onCompare}
        >
          {comparing ? 'Comparing…' : `Compare Selected (${compareIds.length}/2)`}
        </button>
      </div>

      {loading ? (
        <p className="ats-muted-note">Loading analysis history…</p>
      ) : history.length === 0 ? (
        <p className="ats-muted-note">No saved analyses yet.</p>
      ) : (
        <div className="ats-table-wrap">
          <table className="ats-history-table">
            <thead>
              <tr>
                <th>Compare</th>
                <th>Resume</th>
                <th>Target Role</th>
                <th>Company</th>
                <th>Mode</th>
                <th>Score</th>
                <th>Date</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {history.map((h) => (
                <tr key={h.id}>
                  <td>
                    <input
                      type="checkbox"
                      checked={compareIds.includes(h.id)}
                      onChange={() => onToggleCompare(h.id)}
                    />
                  </td>
                  <td>{h.resumeName}</td>
                  <td>{h.targetRole}</td>
                  <td>{h.companyName || '—'}</td>
                  <td>{h.analysisMode === 'JOB_SPECIFIC' ? 'Job Match' : 'General'}</td>
                  <td><strong>{h.atsScore != null ? `${h.atsScore}/100` : '—'}</strong></td>
                  <td>{formatDate(h.createdAt)}</td>
                  <td className="ats-history-actions">
                    <button type="button" className="ats-btn-secondary" onClick={() => onView(h.id)}>View</button>
                    <button type="button" className="ats-btn-danger" onClick={() => onDelete(h.id)}>Delete</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {totalPages > 1 && (
        <div className="ats-pagination">
          <button type="button" className="ats-btn-secondary" disabled={page <= 0} onClick={() => onPageChange(page - 1)}>
            Previous
          </button>
          <span>Page {page + 1} of {totalPages}</span>
          <button type="button" className="ats-btn-secondary" disabled={page + 1 >= totalPages} onClick={() => onPageChange(page + 1)}>
            Next
          </button>
        </div>
      )}

      {comparison && (
        <div className="ats-comparison-panel">
          <h4>Comparison Result</h4>
          <div className={`ats-alert ${comparison.directlyComparable ? 'ats-alert-info' : 'ats-alert-error'}`}>
            {comparison.comparabilityNote}
          </div>
          <div className="ats-skill-stats">
            <span>Previous Score: <strong>{comparison.previousScore}</strong></span>
            <span>Current Score: <strong>{comparison.currentScore}</strong></span>
            <span>Difference: <strong>{comparison.scoreDifference >= 0 ? `+${comparison.scoreDifference}` : comparison.scoreDifference}</strong></span>
          </div>
          <div className="ats-breakdown-grid">
            {(comparison.categoryDeltas || []).map((d) => (
              <div key={d.category} className="ats-cat-card">
                <div className="ats-cat-top">
                  <strong>{d.category}</strong>
                  <span>{d.previousScore} → {d.currentScore} ({d.delta >= 0 ? `+${d.delta}` : d.delta})</span>
                </div>
              </div>
            ))}
          </div>
          {(comparison.newlyMatchedSkills || []).length > 0 && (
            <p><strong>Newly Matched Skills:</strong> {comparison.newlyMatchedSkills.join(', ')}</p>
          )}
          {(comparison.resolvedFormattingIssues || []).length > 0 && (
            <p><strong>Resolved Formatting Issues:</strong> {comparison.resolvedFormattingIssues.join(', ')}</p>
          )}
        </div>
      )}
    </div>
  )
}
