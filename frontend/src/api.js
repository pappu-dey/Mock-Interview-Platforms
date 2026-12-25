import authService from './services/authService.js'

export { authFetch } from './api/api.js'
export const { isAuthenticated, getCurrentUser, clearSession } = authService
