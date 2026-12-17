import React, {useEffect,useState} from 'react'
import {request} from './api.js'
import {remaining,km,progressAt,positionLabel} from './motion.js'

const empty=[]
export function useJourney(ride,role,point,route) {
  const [path,setPath]=useState(empty)
  const [clock,setClock]=useState(0)
  const pickup=ride?.status==='ASSIGNED' && !ride.arrived
  const id=pickup ? ride.id : null
  const moving=pickup || ride?.status==='IN_PROGRESS'
  useEffect(()=>{
    setPath(empty)
    if(!id) return
    const controller=new AbortController()
    request(role+'/rides/'+id+'/approach','GET',undefined,controller.signal)
      .then(points=>{if(!controller.signal.aborted)setPath(points)})
      .catch(()=>{ /* The next stage still works without pickup geometry. */ })
    return ()=>controller.abort()
  },[id,role])
  useEffect(()=>{
    if(!moving)return
    const start=performance.now()
    setClock(0)
    const timer=setInterval(()=>setClock((performance.now()-start)/1000),250)
    return ()=>clearInterval(timer)
  },[ride,moving])
  const points=pickup?path:route?.route?.points
  const progress=React.useMemo(()=>progressAt(points,point),[points,point?.lat,point?.lon])
  const eta=remaining(ride,clock,progress)
  return {point,approach:pickup?path:empty,eta:eta && {...eta,label:positionLabel(point,progress,points?.length)}}
}

export function JourneyInfo({eta,driving}) {
  if (!eta || eta.waiting) return null
  return <div className="journey">
    <progress value={eta.fraction} max="1" aria-label="Пройденная часть маршрута"/>
    <div><strong>{driving?'До точки Б':'До подачи'}</strong>
      <span>{eta.seconds>0 ? '≈ '+Math.ceil(eta.seconds/60)+' мин' : 'Ожидаем подтверждения'}
      {eta.meters!=null && eta.seconds>0 && ' · '+km(eta.meters)}</span></div>
    <small>{eta.label}</small>
  </div>
}
