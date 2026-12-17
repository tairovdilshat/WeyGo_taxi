import test from 'node:test'
import assert from 'node:assert/strict'
import {buildGuide,nextTurn} from '../src/navigation.js'
import {gpsPayload} from '../src/motion.js'

const a={lat:42.87,lon:74.57}
const b={lat:42.871,lon:74.57}
const c={lat:42.871,lon:74.572}
const d={lat:42.872,lon:74.572}
const guide=buildGuide([a,b,c,d])

test('turns update after passing a corner and end at the destination',()=>{
  assert.equal(nextTurn(guide,a,'Б').detail,'Поворот направо')
  assert.equal(nextTurn(guide,a,'Б').text,'Через 110 м')
  assert.equal(nextTurn(guide,{...b,lon:74.571},'Б').detail,'Поворот налево')
  assert.equal(nextTurn(guide,d,'Б').text,'Рядом')
})
test('no directions for missing geometry, expired GPS or a fix outside the route',()=>{
  assert.equal(buildGuide([a,a]),null)
  assert.equal(nextTurn(guide,null,'А'),null)
  assert.equal(nextTurn(guide,{...a,lat:42.89},'А').text,'Вне маршрута')
  assert.equal(nextTurn(guide,gpsPayload({point:a,mode:'gps',timestamp:1},16000).point,'Б'),null)
})
test('small bends and duplicate vertices do not announce extra turns',()=>{
  const path=buildGuide([a,a,{lat:42.8705,lon:74.57001},b,b,c])
  assert.equal(path.bends.length,1)
  assert.equal(nextTurn(path,c,'До пассажира').detail,'До пассажира')
})
