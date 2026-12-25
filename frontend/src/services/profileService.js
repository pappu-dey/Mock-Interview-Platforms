import { authFetch } from '../api/api'

const BASE_URL = '/api/profile'

async function getProfile(signal) {
  return authFetch(BASE_URL, { signal })
}

/**
 * PUT /api/profile
 * Creates or updates the logged-in user's profile in the DB.
 *
 * @param {ProfileData} data
 * @returns {Promise<ProfileData>} — the saved data echoed back by the server
 */
async function saveProfile(data) {
  return authFetch(BASE_URL, {
    method: 'PUT',
    body: JSON.stringify(data),
  })
}

// ─── Public API ───────────────────────────────────────────────────────────────
const profileService = {
  getProfile,
  saveProfile,
}

export default profileService
