import React, { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { MapContainer, TileLayer, Marker, Polyline, useMapEvents } from 'react-leaflet'
import { pathSampler,carHeading } from './motion.js'
import { divIcon } from 'leaflet'
import { basemapURL, center, coordinates, mapPoint } from './geo.js'
const pins = ['А', 'Б'].map(letter => divIcon({
  html: '<span>' + letter + '</span>', className: 'weygo-pin ' + (letter === 'А' ? 'pickup-pin' : 'destination-pin'),
  iconSize: [32, 32], iconAnchor: [16, 39]
}))
const carIcon = divIcon({
  className:'moving-taxi',iconSize:[28,55],iconAnchor:[14,27],
  html:'<img src="/ride-ui/cars/cab.png" width="28" height="55" alt=""/>'
})
function rotate(marker,a,b){
  const img=marker?.getElement()?.firstElementChild
  if(!img)return
  const angle=carHeading(a,b,Number(img.dataset.angle||0))
  img.dataset.angle=String(angle)
  img.style.transform='rotate('+angle+'deg)'
}
const locationIcon=divIcon({className:'driver-dot',iconSize:[19,19],iconAnchor:[10,10]})

function LiveCar({point}){
  const marker=useRef(null)
  const initial=useRef(coordinates(point))
  useEffect(()=>{
    const origin=marker.current?.getLatLng()
    if(!origin)return
    rotate(marker.current,{lat:origin.lat,lon:origin.lng},point)
    const start=performance.now()
    let frame
    const duration=matchMedia('(prefers-reduced-motion:reduce)').matches?1:1200
    function move(now){
      const t=Math.min(1,Math.max(0,(now-start)/duration))
      marker.current?.setLatLng([origin.lat+(point.lat-origin.lat)*t,origin.lng+(point.lon-origin.lng)*t])
      if(t<1)frame=requestAnimationFrame(move)
    }
    frame=requestAnimationFrame(move)
    return ()=>cancelAnimationFrame(frame)
  },[point.lat,point.lon])
  return <Marker ref={marker} position={initial.current} icon={carIcon} interactive={false} keyboard={false} zIndexOffset={900}/>
}

function CarMarker({eta,points}) {
  const marker=useRef(null)
  const sample=React.useMemo(()=>pathSampler(points),[points])
  const previous=useRef({sample,value:0})
  useEffect(()=>{
    if(!eta || !points.length)return
    const start=performance.now()
    rotate(marker.current,sample(Math.max(0,eta.fraction-.002)),sample(Math.min(1,eta.fraction+.002)))
    const from=previous.current.sample===sample ? previous.current.value : eta.fraction
    const duration=matchMedia('(prefers-reduced-motion:reduce)').matches ? 1 : 250
    let frame
    function move(now){
      const t=Math.min(1,(now-start)/duration)
      const value=from+(eta.fraction-from)*t
      previous.current={sample,value}
      marker.current?.setLatLng(coordinates(sample(value)))
      if(t<1) frame=requestAnimationFrame(move)
    }
    frame=requestAnimationFrame(move)
    return ()=>cancelAnimationFrame(frame)
  },[sample,eta?.fraction])
  const anchor=React.useMemo(()=>points.length ? coordinates(points[0]) : null,[points])
  return anchor && eta ? <Marker ref={marker} position={anchor} icon={carIcon} interactive={false} keyboard={false} zIndexOffset={900}/> : null
}

const approximate = result => ['DEMO', 'FALLBACK'].includes(result?.source)

function RouteLine({points, estimated}) {
  const path = React.useMemo(() => points.map(coordinates), [points])
  const options = { lineCap:'round', lineJoin:'round', dashArray:estimated ? '7 9' : null }
  return <>
    <Polyline positions={path} smoothFactor={0.35} interactive={false}
      pathOptions={{...options, color:'#fff', opacity:0.92, weight:8}}/>
    <Polyline positions={path} smoothFactor={0.35} interactive={false}
      pathOptions={{...options, color:'#111', weight:4.5}}/>
  </>
}

function MapTools({ onPoint, positions, route, approach, gps, focus, followKey }) {
  const following = useRef(false)
  const map = useMapEvents({
    click: ({ latlng }) => onPoint?.(mapPoint(latlng)),
    dragstart: () => { following.current=false }
  })
  useEffect(()=>{
    following.current=!!followKey
  },[followKey,focus])
  const frame = useRef(null)
  const lastGPS = useRef(null)
  lastGPS.current = gps
  useEffect(() => {
    const root = map.getContainer().closest('.trip')
    const panel = root.querySelector('.planner')
    const header = document.querySelector('.account')
    frame.current = (moving=false) => {
      const mobile = matchMedia('(max-width:768px)').matches
      const left = mobile ? 0 : panel.getBoundingClientRect().right
      const bottom = mobile ? panel.offsetHeight : 0
      root.style.setProperty('--sheet',bottom+'px')
      const guide=root.querySelector('.turn-guide')
      const top = Math.max(header.getBoundingClientRect().bottom,
        mobile && guide ? guide.getBoundingClientRect().bottom : 0)

      const selected = positions.filter(Boolean)
      if (following.current && lastGPS.current) {
        const zoom=moving ? map.getZoom() : 17
        const anchor=map.project(coordinates(lastGPS.current),zoom)
        const target=map.unproject(anchor.subtract([left/2,(top-bottom)/2]),zoom)
        if(moving) map.panTo(target,{duration:.65,animate:!matchMedia('(prefers-reduced-motion:reduce)').matches})
        else map.setView(target,zoom,{animate:false})
      } else if (selected.length===2) {
        map.fitBounds([...selected,...route,...approach,...(lastGPS.current?[lastGPS.current]:[])].map(coordinates),{
          paddingTopLeft:[left+38,top+50],paddingBottomRight:[mobile?62:78,bottom+34],maxZoom:17,animate:false
        })
      } else {
        const zoom = selected[0]?.accuracy!=null ? 17 : selected.length ? map.getZoom() : 13
        const anchor = map.project(selected.length ? coordinates(selected[0]) : center,zoom)
        map.setView(map.unproject(anchor.subtract([left/2,(top-bottom)/2]),zoom),zoom,{animate:false})
      }
    }
    const observer = new ResizeObserver(() => {
      map.invalidateSize({ animate:false })
      frame.current()
    })
    for (const element of [panel,header,map.getContainer()]) observer.observe(element)
    frame.current()
    return () => observer.disconnect()
  }, [map,positions,route,approach,followKey,focus])
  useEffect(()=>{
    if(following.current && gps) frame.current()
  },[!!gps])
  useEffect(()=>{
    if(following.current && gps) frame.current(true)
  },[gps?.lat,gps?.lon])
  return createPortal(<button className="frame-map" onClick={() => {
    following.current=false
    frame.current()
  }}
    title="Показать маршрут или центр города" aria-label="Показать маршрут или центр города">
    <svg viewBox="0 0 24 24" width="22" height="22" stroke="currentColor" fill="none" strokeWidth="2">
      <path d="M3 9V4h5m8 0h5v5M3 15v5h5m8 0h5v-5"/><circle cx="12" cy="12" r="3"/>
    </svg>
  </button>,document.getElementById('quick-map'))
}

const noRoute = []
export default function CityMap({ positions, result, onPoint, locating, locate, locked, gps, ride, journey, driverMode=false, followKey }) {
  const [failed, setFailed] = useState(false)
  const map = useRef(null)
  const route = result?.route.points ?? noRoute
  const approach = journey?.approach || noRoute
  const [focus,centerGPS]=useState(0)
  const path=ride?.status==='ASSIGNED' ? approach : route
  return <div className="map-wrap">
    <MapContainer center={center} zoom={13} minZoom={3} maxZoom={19} zoomControl={false} fadeAnimation={false}
      attributionControl={false} ref={map} className="city-map">
      <TileLayer url={basemapURL} eventHandlers={{ tileerror: () => setFailed(true), tileload: () => setFailed(false) }}/>
      <MapTools positions={positions} route={route} onPoint={onPoint} approach={approach} gps={journey?.point||gps} focus={focus} followKey={followKey}/>
      {driverMode && approach.length>1 && <RouteLine points={approach} estimated={approach.length===2}/>}
      {!driverMode && approach.length>1 && <Polyline positions={approach.map(coordinates)} interactive={false}
        pathOptions={{color:'#111',weight:4,dashArray:'5 7'}}/>}
      {gps && !journey?.point && <Marker icon={locationIcon} position={coordinates(gps)} zIndexOffset={950} interactive={false} keyboard={false}/>}
      {journey?.point?<LiveCar point={journey.point}/>:!driverMode && <CarMarker eta={journey?.eta} points={path}/>}
      {route.length > 1 && (!driverMode || !approach.length) && <RouteLine points={route} estimated={approximate(result)}/>}
      {positions.map((p, i) => p && <Marker position={coordinates(p)} icon={pins[i]} key={i} interactive={false}/>)}
    </MapContainer>
    <div className="zoom">
      <button type="button" aria-label="Приблизить" onClick={() => map.current.zoomIn()}>+</button>
      <button type="button" aria-label="Отдалить" onClick={() => map.current.zoomOut()}>−</button>
    </div>
    {(!locked || gps) && <button type="button" className="locate" disabled={locating} onClick={gps ? ()=>centerGPS(v=>v+1) : locate}
      aria-label={driverMode?'Следовать за машиной':'Моё местоположение'} title={driverMode?'Следовать за машиной':'Моё местоположение'}>
      <svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
        <circle cx="12" cy="12" r="8"/><path d="M12 0v4m0 16v4M0 12h4m16 0h4"/>
        <circle cx="12" cy="12" r="3" fill="currentColor"/>
      </svg>
    </button>}
    {failed && <span className="map-error" role="status">Не удалось загрузить карту. Проверьте соединение.</span>}
    <div className="credits">© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap contributors</a>
      {result?.source === 'OSRM' && <> · <a href="https://project-osrm.org/">OSRM</a> · <a href="https://www.openstreetmap.org/fixthemap">Исправить карту</a></>}
      {result?.source === 'TOMTOM' && ' · © TomTom'}
    </div>
  </div>
}
