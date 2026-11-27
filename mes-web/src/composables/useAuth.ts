import { computed, ref } from 'vue'
import type { AuthUser } from '../types/mes'

const TOKEN_KEY = 'mes_auth_token'
const USER_KEY = 'mes_auth_user'
const CHANNEL_KEY = 'mes_auth_channel'

function loadStoredUser(): AuthUser | null {
  try {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? (JSON.parse(raw) as AuthUser) : null
  } catch {
    return null
  }
}

export const authToken = ref<string | null>(localStorage.getItem(TOKEN_KEY))
export const authUser = ref<AuthUser | null>(loadStoredUser())
export const authChannel = ref<string>(localStorage.getItem(CHANNEL_KEY) || 'USER_JWT')
export const authNotice = ref<string>('')

export function useAuth() {
  const isAuthenticated = computed(() => Boolean(authToken.value && authUser.value))

  function setSession(token: string, user: AuthUser, channel = 'USER_JWT') {
    authToken.value = token
    authUser.value = user
    authChannel.value = channel
    authNotice.value = ''
    localStorage.setItem(TOKEN_KEY, token)
    localStorage.setItem(USER_KEY, JSON.stringify(user))
    localStorage.setItem(CHANNEL_KEY, channel)
  }

  function updateUser(user: AuthUser) {
    authUser.value = user
    localStorage.setItem(USER_KEY, JSON.stringify(user))
  }

  function clearSession(notice = '') {
    authToken.value = null
    authUser.value = null
    authNotice.value = notice
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
    localStorage.removeItem(CHANNEL_KEY)
  }

  function hasPermission(perm: string): boolean {
    const u = authUser.value
    if (!u) return false
    if (u.roles?.includes('ADMIN')) return true
    return Boolean(u.permissions?.includes(perm))
  }

  function hasAnyPermission(perms: string[]): boolean {
    return perms.some((p) => hasPermission(p))
  }

  function canAccessLine(lineCode?: string | null): boolean {
    const u = authUser.value
    if (!u) return false
    if (u.roles?.includes('ADMIN')) return true
    const scope = (u.lineScope || 'ALL').trim()
    if (!scope || scope.toUpperCase() === 'ALL') return true
    if (!lineCode) return true
    return scope
      .split(',')
      .map((s) => s.trim().toUpperCase())
      .includes(lineCode.trim().toUpperCase())
  }

  return {
    authToken,
    authUser,
    authChannel,
    authNotice,
    isAuthenticated,
    setSession,
    updateUser,
    clearSession,
    hasPermission,
    hasAnyPermission,
    canAccessLine
  }
}
