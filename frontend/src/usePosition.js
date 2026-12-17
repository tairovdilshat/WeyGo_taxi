import {useEffect,useState} from 'react'

export default function usePosition(online) {
  const [point,setPoint]=useState(null)
  const [timestamp,setTimestamp]=useState(0)
  const [mode,setMode]=useState('gps')
  useEffect(()=>{
    if(!online){setPoint(null);setMode('gps');return}
    if(mode!=='gps') return
    let alive=true,watch,expiry,heartbeat,last=0
    const fail=error=>{
      if(!alive) return
      if(error?.code===3) return // watchPosition can recover after a timeout
      setPoint(null)
      setMode('pick')
    }
    const location=navigator.geolocation
    if(!location){fail();return}
    try {
      const record=({coords,timestamp})=>{
        if(alive && Number.isFinite(coords.latitude) && Number.isFinite(coords.longitude)){
          if(!Number.isFinite(timestamp) || timestamp<=last || Date.now()-timestamp>=15000) return
          last=timestamp
          clearTimeout(expiry)
          expiry=setTimeout(()=>{if(alive)setPoint(null)},Math.max(0,15000-(Date.now()-timestamp)))
          setTimestamp(timestamp)
          setPoint({lat:coords.latitude,lon:coords.longitude})
        }
      }
      const options={enableHighAccuracy:true,timeout:12000,maximumAge:5000}
      watch=location.watchPosition(record,fail,options)
      // A stationary device may stop emitting watchPosition callbacks.
      heartbeat=setInterval(()=>{
        if(Date.now()-last>=8000) location.getCurrentPosition(record,fail,{...options,maximumAge:0,timeout:4500})
      },5000)
    } catch {fail()}
    return ()=>{alive=false;clearTimeout(expiry);clearInterval(heartbeat);if(watch!=null)location.clearWatch(watch)}
  },[online,mode])
  function pick(p){setMode('manual');setPoint(p)}
  function change(next){setPoint(null);setMode(next)}
  return {timestamp,point:online?point:null,mode,pick,change}
}
