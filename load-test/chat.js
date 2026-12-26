// Every user asks, reads the whole streamed answer, waits a second and asks again.
import http from 'k6/http'
import { check, sleep } from 'k6'
import { API, USERS, bearer, register } from './common.js'

export const options = {
  scenarios: { chat: { executor: 'constant-vus', vus: USERS, duration: __ENV.DURATION || '40s', gracefulStop: '30s' } },
  thresholds: { checks: ['rate>0.99'] },
}

export const setup = register

const QUESTIONS = ['Good morning', 'Plan my week', 'Write code for a small web server']
let conversationId

export default function (tokens) {
  const body = { conversationId, message: QUESTIONS[__ITER % QUESTIONS.length] }
  const response = http.post(`${API}/chat/stream`, JSON.stringify(body), {
    headers: { ...bearer(tokens), 'Content-Type': 'application/json', Accept: 'text/event-stream' },
    timeout: '120s',
  })
  check(response, { 'the answer is complete': (r) => r.status === 200 && r.body.includes('event:done') })
  const start = /event:start\s+data:(.+)/.exec(response.body || '')
  if (start) conversationId = JSON.parse(start[1]).conversationId
  sleep(1)
}
