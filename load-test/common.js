import http from 'k6/http'
import { fail } from 'k6'

export const API = `${__ENV.BASE_URL || 'http://host.docker.internal:8080'}/api/v1`
export const USERS = Number(__ENV.USERS || 10)

/** One account per virtual user, because limits count per user. */
export function register() {
  const tokens = []
  for (let i = 0; i < USERS; i++) {
    const account = { email: `load-${Date.now()}-${i}@example.com`, password: 'correct-horse-1' }
    const response = http.post(`${API}/auth/register`, JSON.stringify(account), { headers: { 'Content-Type': 'application/json' } })
    if (response.status !== 200) fail(`Cannot register: ${response.status}. Is AUTH_RATE_LIMIT_PER_MINUTE high enough?`)
    tokens.push(response.json('accessToken'))
  }
  return tokens
}

export const bearer = (tokens) => ({ Authorization: `Bearer ${tokens[(__VU - 1) % tokens.length]}` })
