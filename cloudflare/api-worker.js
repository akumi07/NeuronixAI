// Connects api.YOUR-DOMAIN to the backend on Railway, whose free plan has no own domains for containers.
// It also waits until a sleeping backend is awake, so a visitor sees no error. See option C in DEPLOYMENT.md.
//
// Settings of the Worker: BACKEND_URL (https://....up.railway.app) and PROXY_SECRET (the same as in the backend).

const AWAKE_FOR = 4 * 60_000 // Railway puts a service to sleep after 5 to 10 quiet minutes
const WAIT_AT_MOST = 90_000 // two waits stay below the 50 requests that a free Worker may send per visit
let awakeUntil = 0

export default {
  async fetch(request, env) {
    const url = new URL(request.url)
    const base = env.BACKEND_URL.replace(/\/$/, '')

    // Reading may be repeated. Everything else is sent once, so nothing can happen twice.
    for (let tries = request.method === 'GET' || request.method === 'OPTIONS' ? 2 : 1; tries > 0; tries--) {
      if (Date.now() > awakeUntil && !(await wake(base))) break

      const forwarded = new Request(base + url.pathname + url.search, request)
      forwarded.headers.set('X-Proxy-Secret', env.PROXY_SECRET)
      forwarded.headers.set('X-Client-Ip', request.headers.get('CF-Connecting-IP') ?? '')
      const response = await fetch(forwarded, { redirect: 'manual' }).catch(() => null)
      if (response && response.status !== 502) {
        awakeUntil = Date.now() + AWAKE_FOR
        return response
      }
      awakeUntil = 0
    }
    return Response.json({ error: 'SERVICE_UNAVAILABLE' }, { status: 503, headers: { 'Retry-After': '30' } })
  },
}

async function wake(base) {
  const end = Date.now() + WAIT_AT_MOST
  while (Date.now() < end) {
    try {
      const response = await fetch(`${base}/actuator/health/liveness`, { signal: AbortSignal.timeout(5_000) })
      await response.body?.cancel()
      if (response.ok) return true
    } catch { /* still asleep */ }
    await new Promise((resolve) => setTimeout(resolve, 4000))
  }
  return false
}
