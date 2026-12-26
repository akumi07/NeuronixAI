// node --test cloudflare/api-worker.test.mjs
import assert from 'node:assert/strict'
import { beforeEach, mock, test } from 'node:test'

const env = { BACKEND_URL: 'https://backend.example/', PROXY_SECRET: 'secret' }
let calls, answers, worker

beforeEach(async () => {
  calls = []
  mock.method(globalThis, 'setTimeout', (run) => queueMicrotask(run)) // no real waiting
  mock.method(AbortSignal, 'timeout', () => undefined)
  mock.method(globalThis, 'fetch', async (target) => {
    const request = target instanceof Request ? target : new Request(target)
    calls.push(request)
    const status = answers.shift()
    if (!status) throw new TypeError('connection refused')
    return new Response('body', { status })
  })
  worker = (await import(`./api-worker.js?${Math.random()}`)).default // each test starts with a new Worker
})

const paths = () => calls.map((call) => new URL(call.url).pathname)
const visit = (method = 'GET') => worker.fetch(new Request('https://api.example/api/v1/chats?page=2', {
  method, headers: { 'CF-Connecting-IP': '203.0.113.7', 'X-Proxy-Secret': 'forged', 'X-Client-Ip': 'forged' },
}), env)

test('waits for a sleeping backend and then sends the request once', async () => {
  answers = [undefined, 502, 200, 201]
  assert.equal((await visit('POST')).status, 201)
  const health = '/actuator/health/liveness'
  assert.deepEqual(paths(), [health, health, health, '/api/v1/chats'])
  const sent = calls.at(-1)
  assert.equal(sent.url, 'https://backend.example/api/v1/chats?page=2')
  assert.equal(sent.headers.get('X-Proxy-Secret'), 'secret')
  assert.equal(sent.headers.get('X-Client-Ip'), '203.0.113.7')
})

test('does not check again while the backend is awake', async () => {
  answers = [200, 200, 200]
  await visit()
  await visit()
  assert.equal(calls.length, 3)
})

test('repeats reading when the backend fell asleep, but never writing', async () => {
  answers = [200, 502, 200, 200]
  assert.equal((await visit()).status, 200)
  answers = [undefined]
  assert.equal((await visit('POST')).status, 503)
  assert.equal(calls.length, 5)
})
