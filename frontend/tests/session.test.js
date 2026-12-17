import test from 'node:test'
import assert from 'node:assert/strict'
import { request } from '../src/api.js'

function fixture(t, id) {
  const fields = {'account-id':{content:'7'}, 'csrf-token':{content:'old'}, 'csrf-header':{content:'X-CSRF-TOKEN'}}
  globalThis.document = {querySelector: key => fields[key.split('"')[1]]}
  t.after(() => { delete globalThis.document })
  const calls = []
  t.mock.method(globalThis,'fetch',async (path,options) => {
    calls.push(path)
    if (path === '/api/session') return Response.json({id,token:'fresh'})
    return options.headers['X-CSRF-TOKEN']==='fresh' ? Response.json({ok:true}) : new Response(null,{status:403})
  })
  return calls
}

test('one CSRF refresh retries the same authenticated request',async t => {
  const calls = fixture(t,7)
  assert.deepEqual(await request('driver/rides/1/arrive','POST'),{ok:true})
  assert.deepEqual(calls,['/api/driver/rides/1/arrive','/api/session','/api/driver/rides/1/arrive'])
})
test('never replay a booking under another account',async t => {
  const calls = fixture(t,8)
  await assert.rejects(request('client/rides','POST',{}),/Аккаунт изменился/)
  assert.equal(calls.length,2)
})
