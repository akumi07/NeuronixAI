// Every user uploads PDFs of 20 pages and waits until each one can be searched.
import http from 'k6/http'
import { check, sleep } from 'k6'
import { Trend } from 'k6/metrics'
import { API, USERS, bearer, register } from './common.js'

export const options = {
  scenarios: { upload: { executor: 'per-vu-iterations', vus: USERS, iterations: Number(__ENV.FILES || 4), maxDuration: '3m' } },
  thresholds: { checks: ['rate>0.99'] },
}

export const setup = register

const ready = new Trend('time_until_ready', true)

/** Different text every time, because the same file is stored only once. */
function pdf(pages) {
  const objects = ['<< /Type /Catalog /Pages 2 0 R >>', null, '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>']
  const kids = []
  for (let page = 0; page < pages; page++) {
    let text = 'BT /F1 9 Tf 12 TL 40 740 Td'
    for (let line = 0; line < 50; line++) text += ` (User ${__VU} file ${__ITER} page ${page} line ${line}: every employee receives paid vacation days.) Tj T*`
    text += ' ET'
    kids.push(`${objects.length + 1} 0 R`)
    objects.push(`<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 3 0 R >> >> /Contents ${objects.length + 2} 0 R >>`)
    objects.push(`<< /Length ${text.length} >>\nstream\n${text}\nendstream`)
  }
  objects[1] = `<< /Type /Pages /Kids [${kids.join(' ')}] /Count ${pages} >>`
  let file = '%PDF-1.4\n'
  const offsets = objects.map((body, i) => { const at = file.length; file += `${i + 1} 0 obj\n${body}\nendobj\n`; return at })
  const xref = file.length
  const table = offsets.map((o) => `${String(o).padStart(10, '0')} 00000 n \n`).join('')
  return `${file}xref\n0 ${objects.length + 1}\n0000000000 65535 f \n${table}trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xref}\n%%EOF`
}

export default function (tokens) {
  const headers = bearer(tokens)
  const started = Date.now()
  const upload = http.post(`${API}/documents`, { file: http.file(pdf(20), `load-${__VU}-${__ITER}.pdf`, 'application/pdf') }, { headers, tags: { name: 'upload' } })
  if (!check(upload, { 'the upload is accepted': (r) => r.status === 200 })) return

  let status
  while (Date.now() - started < 120000) {
    status = http.get(`${API}/documents/${upload.json('id')}`, { headers, tags: { name: 'status' } }).json('status')
    if (status === 'READY' || status === 'FAILED') break
    sleep(0.5)
  }
  if (check(status, { 'the PDF can be searched': (s) => s === 'READY' })) ready.add(Date.now() - started)
}
