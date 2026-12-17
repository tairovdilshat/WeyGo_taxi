import {carHeading, distance, pathSampler, progressAt} from './motion.js'

// Estimate bends from the road geometry. Sample either side to ignore short GPS-scale kinks.
export function buildGuide(points) {
  if (!points || points.length < 2) return null
  const offsets = [0]
  for (let i=1; i<points.length; i++) offsets.push(offsets[i-1]+distance(points[i-1],points[i]))
  const length = offsets.at(-1)
  if (!length) return null
  const sample = pathSampler(points)
  const bends = []
  for (let i=1; i<points.length-1; i++) {
    const at = offsets[i]
    if (at < 8 || length-at < 8) continue
    const before = carHeading(sample((at-22)/length), points[i])
    const angle = carHeading(points[i], sample((at+22)/length), before)-before
    if (Math.abs(angle)<40) continue
    const last = bends.at(-1)
    if (last && at-last.at<28 && angle*last.angle>0) {
      if (Math.abs(last.angle)>=Math.abs(angle)) continue
      bends.pop()
    }
    bends.push({at,angle})
  }
  return {points,length,bends}
}

export function nextTurn(guide, fix, destination) {
  if (!guide || !fix) return null
  const progress = progressAt(guide.points,fix,45)
  if (progress==null) return {symbol:'↗',text:'Вне маршрута',detail:'Сверьтесь с картой'}
  const at = progress*guide.length
  const turn = guide.bends.find(bend=>bend.at>at+3)
  const meters = (turn?.at ?? guide.length)-at
  const range = meters>=1000 ? (meters/1000).toFixed(1).replace('.',',')+' км'
    : Math.max(10,Math.round(meters/10)*10)+' м'
  if (!turn) return {symbol:'⚑', text:meters<20?'Рядом':range, detail:destination}
  const [symbol,detail] = Math.abs(turn.angle)>155 ? ['↶','Разворот']
    : turn.angle>0 ? ['↱','Поворот направо'] : ['↰','Поворот налево']
  return {symbol,text:meters<12?'Сейчас':'Через '+range,detail}
}
