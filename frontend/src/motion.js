export const fares = { ECONOMY:'Эконом', COMFORT:'Комфорт', BUSINESS:'Бизнес' }
export const km = meters => (meters / 1000).toLocaleString('ru-RU',{maximumFractionDigits:2}) + ' км'
const rad = n => n*Math.PI/180
export function distance(a,b) {
  const h = Math.sin(rad(b.lat-a.lat)/2)**2 + Math.cos(rad(a.lat))*Math.cos(rad(b.lat))*Math.sin(rad(b.lon-a.lon)/2)**2
  return 12742000*Math.asin(Math.sqrt(Math.min(1,h)))
}
export function nearby(offers,point) {
  if (!point) return offers
  return offers.map(item => {
    const meters = Math.round(distance(point,item.from)*1.25)
    return {...item,pickupMeters:meters,pickupMinutes:Math.max(1,Math.ceil(meters/500))}
  }).sort((a,b) => a.pickupMeters-b.pickupMeters || a.id-b.id)
}

// Distance-weighted interpolation avoids slowing down where a road has many vertices.
export function pathSampler(points) {
  const lengths = [0]
  for(let i=1;i<points.length;i++) lengths.push(lengths[i-1]+distance(points[i-1],points[i]))
  return fraction => {
    if(points.length<2 || !lengths.at(-1)) return points[0]
    const target=Math.min(1,Math.max(0,fraction))*lengths.at(-1)
    let lo=1,hi=points.length-1
    while(lo<hi){
      const mid=(lo+hi)>>1
      if(lengths[mid]<target) lo=mid+1
      else hi=mid
    }
    const a=points[lo-1],b=points[lo]
    const t=(target-lengths[lo-1])/(lengths[lo]-lengths[lo-1] || 1)
    return {lat:a.lat+(b.lat-a.lat)*t,lon:a.lon+(b.lon-a.lon)*t}
  }
}

export function remaining(ride,delta=0,progress=null) {
  if(!ride || !['ASSIGNED','IN_PROGRESS'].includes(ride.status)) return null
  const pickup=ride.status==='ASSIGNED'
  const total=pickup ? ride.approachSeconds : ride.seconds
  const left=pickup ? ride.pickupSeconds : total-(ride.elapsedSeconds ?? 0)
  if (pickup && ride.arrived) return {waiting:true,fraction:1}
  if (!Number.isFinite(total) || total<=0 || !Number.isFinite(left)) return null
  const seconds=progress==null ? Math.max(0,Math.min(total,left-delta)) : Math.round(total*(1-progress))
  const meters=pickup ? ride.approachMeters : ride.meters
  return {fraction:1-seconds/total,seconds,meters:meters==null?null:meters*seconds/total}
}

// Only trust a route projection close to the road. Off route the marker still uses GPS.
export function progressAt(points,fix,maxGap=100){
  if(!fix || !points?.length)return null
  let best=maxGap,along=null,total=0
  const scale=Math.cos(rad(fix.lat))
  for(let i=1;i<points.length;i++){
    const a=points[i-1], b=points[i]
    const x=(b.lon-a.lon)*scale, y=b.lat-a.lat
    const length=distance(a,b)
    if(!length)continue
    const t=Math.max(0,Math.min(1,((fix.lon-a.lon)*scale*x+(fix.lat-a.lat)*y)/(x*x+y*y)))
    const gap=distance(fix,{lat:a.lat+t*y,lon:a.lon+t*(b.lon-a.lon)})
    if(gap<best){best=gap;along=total+t*length}
    total+=length
  }
  return along==null || !total ? null : along/total
}

export function positionLabel(point,progress,pointCount){
  if(!point)return pointCount>1?'Позиция по маршруту':'Время в пути указано примерно'
  return progress==null?'Автомобиль на карте · время ориентировочное':'Позиция автомобиля обновляется'
}

export function gpsPayload(gps,now=Date.now()){
  const ageMillis=Math.round(now-gps?.timestamp)
  if(gps?.mode!=='gps' || !gps.point || !Number.isFinite(ageMillis) || ageMillis<0 || ageMillis>=15000)
    return {point:null,ageMillis:0}
  return {point:gps.point,ageMillis}
}

// Leaflet positions the outer element. Only the inner vehicle turns.
export function carHeading(a,b,previous=0){
  if(!a || !b || distance(a,b)<0.3)return previous
  const angle=Math.atan2((b.lon-a.lon)*Math.cos(rad(a.lat)),b.lat-a.lat)*180/Math.PI
  return previous+((angle-previous)%360+540)%360-180
}

const bishkek=new Intl.DateTimeFormat('sv-SE',{timeZone:'Asia/Bishkek',year:'numeric',month:'2-digit',day:'2-digit'})
export function weekIncome(rides,now=Date.now()){
  const days=Array.from({length:7},(_,i)=>{
    const date=new Date(now-(6-i)*86400000)
    return {date:bishkek.format(date),day:date.toLocaleDateString('ru-RU',{timeZone:'Asia/Bishkek',weekday:'short'}),sum:0}
  })
  for(const ride of rides){
    if(!ride.completedAt)continue
    const date=new Date(ride.completedAt)
    if(!Number.isFinite(date.getTime()))continue
    const item=days.find(d=>d.date===bishkek.format(date))
    if(item)item.sum+=ride.net
  }
  return days
}
