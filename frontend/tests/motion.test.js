import test from 'node:test'
import assert from 'node:assert/strict'
import { nearby,pathSampler,remaining,progressAt,gpsPayload,carHeading,weekIncome,positionLabel } from '../src/motion.js'
const a={lat:42.8746,lon:74.5698}
const b={lat:42.8846,lon:74.5698}
test('pickup order uses location before limiting the feed',()=>{
  const list=Array.from({length:33},(_,id)=>({id,from:b}))
  list.push({id:50,from:a})
  const result=nearby(list,a)
  assert.equal(result[0].id,50)
  assert.equal(result[1].pickupMinutes,3)
  assert.equal(list[0].id,0)
})
test('car moves by distance on uneven segments',()=>{
  const at=pathSampler([a,a,{...a,lat:42.875},b])
  assert.ok(Math.abs(at(.5).lat-42.8796)<.00001)
  assert.deepEqual(at(1),b)
})
test('pickup and destination ETA share progress and clamp after arrival',()=>{
  const ride={status:'ASSIGNED',approachSeconds:120,pickupSeconds:60,approachMeters:800}
  assert.deepEqual(remaining(ride),{seconds:60,meters:400,fraction:.5})
  const moving={status:'IN_PROGRESS',seconds:200,elapsedSeconds:99,meters:1000}
  assert.deepEqual(remaining(moving,1),{seconds:100,meters:500,fraction:.5})
  assert.equal(remaining(moving,200).meters,0)
  assert.equal(remaining({status:'COMPLETED'}),null)
})

test('a fresh fix drives both ETA and distance, even if clock expired',()=>{
  const route=[a,a,{...a,lat:42.876},b]
  const half=progressAt(route,{lat:42.8796,lon:74.5698})
  const ride={status:'IN_PROGRESS',seconds:300,meters:1200,elapsedSeconds:450}
  assert.ok(Math.abs(remaining(ride,0,half).seconds-150)<.01)
  assert.ok(Math.abs(remaining(ride,0,half).meters-600)<.01)
  assert.equal(progressAt(route,{lat:41,lon:74}),null)
  assert.equal(progressAt([a,a],a),null)
  assert.equal(progressAt(route,null),null)
})
test('never share manual, expired or invalid fixes with passenger',()=>{
  const gps={mode:'gps',point:a,timestamp:20000}
  assert.deepEqual(gpsPayload(gps,21000),{point:a,ageMillis:1000})
  assert.equal(gpsPayload(gps,35000).point,null)
  assert.equal(gpsPayload({...gps,mode:'manual'},21000).point,null)
  assert.equal(gpsPayload({...gps,timestamp:undefined},21000).point,null)
  assert.equal(gpsPayload(null).point,null)
})

test('round GPS estimate to seconds before rounding up to minutes',()=>{
  const trip={status:'IN_PROGRESS',seconds:720,meters:4200,elapsedSeconds:120}
  const fix={lat:42.885,lon:74.585}
  const fraction=progressAt([{lat:42.88,lon:74.56},{lat:42.89,lon:74.61}],fix)
  assert.equal(Math.ceil(remaining(trip,0,fraction).seconds/60),6)
})

test('vehicle turns through the shortest arc and ignores GPS jitter',()=>{
  assert.equal(carHeading(a,b),0)
  assert.equal(carHeading(a,{...a,lon:a.lon+.01}),90)
  assert.equal(carHeading(a,a,127),127)
  assert.ok(carHeading(b,{...a,lon:a.lon-.0001},179)>180)
})
test('wallet includes the last seven local days and only completed income',()=>{
  const days=weekIncome([
    {completedAt:'2026-12-16T18:01:00Z',net:123},
    {completedAt:'2026-12-16T17:59:00Z',net:90},
    {completedAt:'2026-12-10T17:59:00Z',net:777},
    {completedAt:null,net:500}
  ],Date.parse('2026-12-17T01:00:00Z'))
  assert.deepEqual(days.map(d=>d.sum),[0,0,0,0,0,90,123])
})

test('position captions distinguish estimated, missing and live positions',()=>{
  assert.equal(positionLabel(null,null,4),'Позиция по маршруту')
  assert.equal(positionLabel(null,null,0),'Время в пути указано примерно')
  assert.equal(positionLabel(a,0,4),'Позиция автомобиля обновляется')
  assert.match(positionLabel(a,null,4),/ориентировочное/)
})

test('trip starts at zero until elapsed time arrives',()=>{
  const ride={status:'IN_PROGRESS',seconds:660,meters:7500}
  assert.deepEqual(remaining(ride),{fraction:0,seconds:660,meters:7500})
  assert.equal(remaining({...ride,elapsedSeconds:330}).fraction,.5)
  assert.equal(remaining({...ride,seconds:NaN}),null)
})
