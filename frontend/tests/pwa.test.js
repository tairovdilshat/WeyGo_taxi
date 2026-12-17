import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { runInNewContext } from 'node:vm'

const asset = path => readFileSync(new URL('../../src/main/resources/static/' + path, import.meta.url), 'utf8')

test('offline fallback handles navigation only and skips private requests', async () => {
  const handlers = {}
  const origin = 'https://weygo.test'
  runInNewContext(asset('sw.js'), {
    self: { location: { origin }, addEventListener: (key, fn) => { handlers[key] = fn } },
    URL, fetch: async () => { throw Error('offline') },
    caches: { match: async path => path }
  })
  function request(path, method = 'GET', mode = 'navigate') {
    let response
    handlers.fetch({ request: { url: new URL(path, origin).href, method, mode },
      respondWith: value => { response = value } })
    return response
  }
  assert.equal(await request('/client/home'), '/offline.html')
  assert.equal(request('/api/session'), undefined)
  assert.equal(request('/login/client', 'POST'), undefined)
  assert.equal(request('/driver/home', 'GET', 'cors'), undefined)
  assert.equal(request('https://other.test/'), undefined)
})

test('installation requires a secure context and a browser prompt', async () => {
  const button = { hidden: true }
  const handlers = {}
  const window = { addEventListener: (key, fn) => { handlers[key] = fn } }
  const context = { window, navigator: { serviceWorker: { register: async () => {} } },
    document: { querySelector: () => button }, matchMedia: () => ({matches: false}) }
  runInNewContext(asset('pwa.js'), context)
  assert.equal(handlers.beforeinstallprompt, undefined)
  window.isSecureContext = true
  runInNewContext(asset('pwa.js'), context)
  assert.equal(button.hidden, true)
  let called = false
  handlers.beforeinstallprompt({ preventDefault() {}, prompt() { called = true } })
  assert.equal(button.hidden, false)
  await button.onclick()
  assert.equal(called, true)
  assert.equal(button.hidden, true)
})
