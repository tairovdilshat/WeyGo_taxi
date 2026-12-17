import test from 'node:test'
import assert from 'node:assert/strict'
import { basemapURL, currentPosition, photonURL, locations, coordinates, mapPoint, reverseAddress, osmPlaces, timeCoefficient, surgeCoefficient } from '../src/geo.js'

test('a single geolocation reading becomes point A with accuracy', async () => {
  const point = await currentPosition({ getCurrentPosition(success, failure, options) {
    assert.equal(options.timeout, 12000)
    success({ coords: { latitude: 42.875, longitude: 74.57, accuracy: 20 } })
  } })
  assert.deepEqual(coordinates(point), [42.875, 74.57])
  assert.equal(point.accuracy, 20)
})

test('permission denial, timeout and unavailable geolocation allow manual selection', async () => {
  await assert.rejects(currentPosition(null), /вручную/)
  for (const code of [1, 2, 3]) {
    await assert.rejects(currentPosition({ getCurrentPosition(ok, fail) { fail({ code }) } }), /вручную/)
  }
})

test('the original OSM raster needs no provider key', () => {
  assert.equal(basemapURL, 'https://tile.openstreetmap.org/{z}/{x}/{y}.png')
})

test('Photon uses a Bishkek bias and keeps the query intact', () => {
  const params = new URL(photonURL('  ЦУМ & центр  ')).searchParams
  assert.equal(params.get('lat'), '42.8746')
  assert.equal(params.get('lang'), 'default')
  assert.equal(params.get('lon'), '74.5698')
  assert.equal(params.get('bbox'), '74.30,42.65,74.85,43.05')
  assert.equal(params.get('q'), 'ЦУМ & центр')
})

test('GeoJSON longitude comes first, Leaflet latitude comes first', () => {
  const options = locations({features: [{geometry:{type:'Point', coordinates:[74.58,42.9]},
    properties:{name:'ЦУМ', city:'Бишкек'}}, {}]})
  assert.equal(options.length, 1)
  assert.equal(options[0].label, 'ЦУМ, Бишкек')
  assert.deepEqual(coordinates(options[0]), [42.9,74.58])
})

test('admin preview uses the same bounds and modes as the service', () => {
  assert.equal(timeCoefficient(1), '1.00')
  assert.equal(timeCoefficient(10), '1.90')
  assert.equal(surgeCoefficient(1.25, true, 1.02), '1.28')
  assert.equal(surgeCoefficient(1.25, false, 2), '1.25')
  assert.equal(surgeCoefficient(2.5, true, 2), '3.00')
})

test('Leaflet lng is sent as lon and a nearby address keeps the exact pickup point', async t => {
  const point = mapPoint({ lat: 42.8746, lng: 74.5698 })
  let url
  t.mock.method(globalThis, 'fetch', async request => {
    url = new URL(request)
    return { ok: true, json: async () => ({ features: [
      { geometry: {type:'Point', coordinates:[74.5699,42.8746]}, properties:{street:'проспект Чүй',housenumber:'12'} }
    ] }) }
  })
  assert.equal(await reverseAddress(point, new AbortController().signal), 'проспект Чүй 12')
  assert.equal(url.searchParams.get('lon'), '74.5698')
  assert.equal(url.searchParams.get('lang'), 'default')
  assert.deepEqual(coordinates(point), [42.8746, 74.5698])
})

test('a numbered street can still be refined to a house via Nominatim', async t => {
  const building = { lat:'42.8746', lon:'74.5698', address:{road:'улица 7 Апреля',house_number:'10а',city:'Бишкек'} }
  assert.equal(osmPlaces([building])[0].label, 'улица 7 Апреля 10а, Бишкек')
  globalThis.document = { querySelector: () => ({ content:'csrf' }) }
  t.after(() => { delete globalThis.document })
  t.mock.method(globalThis, 'fetch', async url => ({ok:true, json:async () =>
    url === '/api/client/address' ? building : {features:[
      {geometry:{type:'Point',coordinates:[74.5698,42.8746]},properties:{street:'улица 7 Апреля'}}
    ]}}))
  assert.equal(await reverseAddress({ lat:42.8746, lon:74.5698 }, new AbortController().signal), 'улица 7 Апреля 10а')
})

test('no usable result falls back to coordinates and cancelled lookups stay cancelled', async t => {
  t.mock.method(globalThis, 'fetch', async () => { throw new Error('offline') })
  const point = {lat:42.8746,lon:74.5698}
  assert.equal(await reverseAddress(point, new AbortController().signal), 'Точка на карте (42.8746, 74.5698)')
  await assert.rejects(reverseAddress(point, AbortSignal.abort()), { name:'AbortError' })
})
