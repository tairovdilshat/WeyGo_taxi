import React,{useEffect,useState} from 'react'
import {MapContainer,Marker,TileLayer,Polyline,Circle,Popup,useMap} from 'react-leaflet'
import {divIcon} from 'leaflet'
import {center,basemapURL,coordinates} from './geo.js'
import {request} from './api.js'
import {useData} from './Admin.jsx'

const icon=(text,kind)=>divIcon({className:'fleet-pin '+kind,html:text,iconSize:[34,34]})
const pin=icon('А',''),end=icon('Б','')
const car=icon('<svg width="22" height="22" viewBox="0 0 24 24" fill="white"><path d="M3 10l3-6h12l3 6 1 1v8h-4v-2H6v2H2v-8z"/><path d="m6 9 2-4h8l2 4z" fill="black"/><circle cx="6" cy="13" r="1.5" fill="black"/><circle cx="18" cy="13" r="1.5" fill="black"/></svg>','fleet-car')
function Frame({order,focus}){
 const map=useMap()
 useEffect(()=>{
  if(order)map.fitBounds([[order.lat,order.lon],[order.endLat,order.endLon]],{padding:[45,45],maxZoom:16})
  else if(focus)map.setView(coordinates(focus),15)
 },[map,order?.id,focus])
 return null
}
export default function Fleet({initial}){
 const {data,notice}=useData('fleet',3000)
 const [mode,filter]=useState('all'),[selected,select]=useState(initial),[focus,move]=useState(null)
 const [now,tick]=useState(Date.now)
 useEffect(()=>{
  const timer=setInterval(()=>tick(Date.now()),3000)
  return ()=>clearInterval(timer)
 },[])
 const [heat,toggle]=useState(true),[route,setRoute]=useState(null)
 const orders=(data?.rides||[]).filter(r=>[r.lat,r.lon,r.endLat,r.endLon].every(Number.isFinite))
 const active=orders.find(r=>r.id===selected)
 const drivers=(data?.drivers||[]).map(d=>({...d,fix:now-Date.parse(data.positions[d.id]?.at)<45000?data.positions[d.id]:null,order:data.rides.find(r=>r.driverId===d.id)}))
   .filter(d=>mode==='all'||Boolean(d.order)===(mode==='busy'))
 useEffect(()=>{
  setRoute(null)
  if(!active)return
  const control=new AbortController()
  request('admin/orders/'+active.id+'/path','GET',undefined,control.signal)
   .then(path=>{if(!control.signal.aborted)setRoute(path)})
   .catch(()=>{if(!control.signal.aborted)setRoute([])})
  return ()=>control.abort()
 },[active?.id])
 const line=active && (route?.length?route.map(coordinates):[[active.lat,active.lon],[active.endLat,active.endLon]])
 return <>
 {notice}
 <div className="desk-filters">
  <select aria-label="Водители" value={mode} onChange={e=>filter(e.target.value)}>
   <option value="all">Все на линии</option><option value="free">Свободные</option><option value="busy">Занятые</option>
  </select>
  <select aria-label="Маршрут заказа" value={active?.id||''} onChange={e=>{select(Number(e.target.value));move(null)}}>
   <option value="">Все заказы</option>
   {orders.map(o=><option key={o.id} value={o.id}>№{o.id} · {o.pickup} → {o.destination}</option>)}
  </select>
  <label className="share-position"><input type="checkbox" checked={heat} onChange={()=>toggle(!heat)}/>Зоны ожидания</label>
 </div>
 <div className="fleet-layout">
 <div className="fleet-canvas">
 <MapContainer center={center} zoom={13} className="city-map" attributionControl={false} zoomControl={false}>
  <TileLayer url={basemapURL}/>
  <Frame order={active} focus={focus}/>
  {drivers.filter(d=>d.fix).map(d=><Marker key={d.id} position={coordinates(d.fix.point)} icon={car}>
   <Popup>{d.name} · {d.plate} · {d.fix.manual?'Выбрано на карте':'Определено автоматически'} · {d.order?'Заказ №'+d.order.id:'Свободен'}</Popup>
  </Marker>)}
  {orders.filter(o=>!active || o.id===selected).map(o=><React.Fragment key={o.id}>
   {heat && o.status==='WAITING' && <Circle center={[o.lat,o.lon]} radius={500} pathOptions={{color:'#111',weight:1,fillOpacity:.12}}/>}
   <Marker position={[o.lat,o.lon]} icon={pin} eventHandlers={{click:()=>select(o.id)}}/>
  </React.Fragment>)}
  {active && <><Polyline positions={line} pathOptions={{color:'#111',weight:4,dashArray:route?.length?null:'7 5'}}/>
   <Marker position={[active.endLat,active.endLon]} icon={end}/></>}
 </MapContainer>
 <a className="credits" href="https://www.openstreetmap.org/copyright">© OpenStreetMap contributors</a>
 </div>
 <section className="admin-panel"><h2>Водители · {drivers.length}</h2>
  <p className="hint">Показаны позиции водителей на линии за последние 45 секунд. Круги отмечают радиус 500 м вокруг ожидающих заказов.</p>
  {active && <p>№{active.id} · {active.pickup} → {active.destination}{!route?.length && ' · по прямой'}</p>}
  {drivers.map(d=><button key={d.id} disabled={!d.fix} className="fleet-driver" onClick={()=>{select(0);move(d.fix.point)}}>
   {d.name} · {d.plate}<small>{d.order?'Занят':'Свободен'} · {d.fix?d.fix.manual?'Выбрано на карте':'Определено автоматически':'Местоположение неизвестно'}</small></button>)}
 </section></div></>
}
