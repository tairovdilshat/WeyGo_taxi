import test from 'node:test'
import assert from 'node:assert/strict'
import {sampleFares} from '../src/pricing.js'
const rates={base:60,km:14,minute:2,economy:1,comfort:1.3,business:1.7}
test('traffic changes time and fares for the same admin example',()=>{
  assert.deepEqual(sampleFares(rates,1,1),{seconds:900,prices:{economy:160,comfort:208,business:272}})
  assert.deepEqual(sampleFares(rates,1.9,1),{seconds:1710,prices:{economy:187,comfort:243,business:318}})
})
test('tariff edits and demand are reflected before rounding',()=>{
  assert.equal(sampleFares({...rates,minute:'0'},1.9,1.5).prices.economy,195)
  assert.equal(sampleFares({...rates,km:'15'},1.9,1.5).prices.economy,288)
})
