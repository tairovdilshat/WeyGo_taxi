import React,{useEffect,useRef,useState} from 'react'
import { Icon } from './RideUI.jsx'
import { request } from './api.js'
import { fares } from './motion.js'
import { Traffic,Preview } from './Settings.jsx'
import Fleet from './Fleet.jsx'
import Reports from './Reports.jsx'

const pages={
 dashboard:['Обзор','M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z'],
 map:['Карта','M2 5l7-3 6 3 7-3v17l-7 3-6-3-7 3zM9 2v17m6 3V5'],
 orders:['Заказы','M5 3h14v19l-4-2-3 2-3-2-4 2zM9 8h6m-6 5h6'],
 drivers:['Водители','M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0zM3 11h18m-9 10V11'],
 passengers:['Пассажиры','M14 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0zM2 21v-2a8 6 0 0 1 16 0v2M18 4q6 3 0 7m1 3q4 2 3 7'],
 vehicles:['Автомобили','M3 11l3-7h12l3 7v8H3zm0 0h18M6 15h2m8 0h2M5 19v2m14-2v2'],
 finance:['Финансы','M3 6h18v14H3V5l14-3v4m4 5h-6v4h6'],
 pricing:['Тарифы','M3 3h9l10 10-9 9L3 12zM9 8a1 1 0 1 1-2 0 1 1 0 1 1 2 0'],
 traffic:['Пробки и спрос','M2 13h5l3-10 4 18 3-8h5'],
 analytics:['Аналитика','M3 21V3m0 18h19M8 17v-5m6 5V5m6 12V9'],
 settings:['Настройки','M3 6h5m4 0h9M3 17h10m4 0h4M8 4h4v4H8zm5 11h4v4h-4z']
}
const state={WAITING:'Поиск',ASSIGNED:'Подача',IN_PROGRESS:'В пути',COMPLETED:'Завершён',CANCELLED:'Отменён'}
const page=location.pathname.split('/').pop()
const params=new URLSearchParams(location.search)
const url=(key)=>'/admin/'+key
const root=document.getElementById('ride-app')
const name=root.dataset.name
const prefKey='weygo.desk.'+document.querySelector('meta[name="account-id"]')?.content
function preferences(){
 try{return JSON.parse(localStorage.getItem(prefKey))||{}}catch{return {}}
}
const initial=preferences()
const frequency=[5,10,30].includes(initial.frequency)?initial.frequency:5
const stamp=date=>date?new Date(date).toLocaleString('ru-RU',{timeZone:'Asia/Bishkek',day:'2-digit',month:'short',hour:'2-digit',minute:'2-digit'}):''
export function useData(path,ms=15000){
 if(ms===5000)ms=frequency*1000
 const [response,setResponse]=useState(null),[error,setError]=useState(''),[version,bump]=useState(0)
 useEffect(()=>{
  if(!path)return
  const controller=new AbortController()
  let timer
  async function refresh(){
   try {
    const value=await request('admin/'+path,'GET',undefined,controller.signal)
    if(!controller.signal.aborted){setResponse({path,value});setError('')}
   } catch(e){if(!controller.signal.aborted)setError(e.message)}
   finally{if(ms && !controller.signal.aborted)timer=setTimeout(refresh,ms)}
  }
  refresh()
  return ()=>{controller.abort();clearTimeout(timer)}
 },[path,ms,version])
 const data=response?.path===path?response.value:null
 return {data,reload:()=>bump(n=>n+1),notice:!path?null:error?<p role="alert">{error}</p>:!data?<p role="status">Загрузка…</p>:null}
}

function Photo({id,type,label}) {
 const [failed,set]=useState(false)
 return failed?<small>{label} недоступно</small>:<img src={'/api/admin/people/'+id+'/photos/'+type} loading="lazy" alt={label} onError={()=>set(true)}/>
}
function Detail({row,order,driver,close,refresh}){
 const ref=useRef(null)
 const {data,notice}=useData(order?null:'people/'+row.id,0)
 const [show,setShow]=useState(false),[error,setError]=useState(''),[busy,setBusy]=useState(false)
 useEffect(()=>{ref.current.showModal()},[])
 const action=(title,step)=><button disabled={busy} className={step==='approve'?'primary':'secondary'} onClick={async()=>{
  if(!confirm(title+' · №'+row.id+'?'))return
  setBusy(true)
  try{
   await request('admin/'+(order?'orders':'people')+'/'+row.id+'/'+step,'POST')
   refresh();close()
  }catch(e){setError(e.message);setBusy(false)}
 }}>{title}</button>
 return <dialog className="driver-drawer desk-detail" ref={ref} onCancel={close} onClick={e=>{if(e.target===ref.current)close()}}>
  <div><div className="drawer-header"><h2>{order?'Заказ №'+row.id:row.name}</h2><button aria-label="Закрыть" onClick={close}><Icon name="close"/></button></div>
  {order?<><b>{row.status==='ASSIGNED' && row.arrivedAt?'Ожидает':state[row.status]} · {stamp(row.createdAt)}</b><p>{row.pickup} → {row.destination}</p>
   <p>{fares[row.tariff]} · {row.price??'—'} сом</p>
   {row.meters!=null && <p>{(row.meters/1000).toFixed(1)} км · {Math.ceil(row.seconds/60)} мин</p>}
   <p>Пассажир · {row.passenger||'Без профиля'}</p><p>Водитель · {row.driver||'Не назначен'}</p>
   {row.completedAt && <p>Завершён · {stamp(row.completedAt)}</p>}
   {row.rating && <p>Оценка · {row.rating} из 5</p>}
   {['WAITING','ASSIGNED','IN_PROGRESS'].includes(row.status) && <a href={url('map?order='+row.id)}>На карте →</a>}
   {['WAITING','ASSIGNED'].includes(row.status) && action('Отменить заказ','cancel')}</>:<>
   {notice}
   {data && <><p>Завершено поездок · {data.completed}</p>
   {driver && <><p>Рейтинг · {data.rating?.toFixed(2)??'Нет оценок'}</p>
    {data.document && <><p>{row.color} {row.brand} {row.model} · {row.plate}</p>
     <div className="desk-photos"><Photo id={row.id} type="driver" label="Фото водителя"/><Photo id={row.id} type="car" label="Фото автомобиля"/></div>
     <button className="secondary" onClick={()=>setShow(!show)}>{show?'Скрыть документ':'Проверить документ'}</button>
     {show && <><p>{data.document} · {data.issuedBy} · {data.issuedOn}</p><Photo id={row.id} type="document" label="Фото документа"/></>}
     {row.review && row.review!=='APPROVED' && action('Одобрить водителя','approve')}
     {row.review==='PENDING' && action('Отклонить заявку','reject')}</>}
    </>}
   <a href={url('orders?person='+row.id)}>История заказов →</a>
   {row.blocked?action('Разблокировать','unblock'):action('Заблокировать','block')}</>}
  </>}
  {error && <p role="alert">{error}</p>}</div></dialog>
}

function Directory({reload}){
 const order=page==='orders',driver=page==='drivers'||page==='vehicles',car=page==='vehicles'
 const [q,setQ]=useState(params.get('q')||''),[term,setTerm]=useState(q),[index,setIndex]=useState(0),[row,select]=useState(null)
 const [filter,setFilter]=useState(params.get('filter')||'')
 const person=order?params.get('person'):null
 const filters=order?{ACTIVE:'Активные',...state}:driver?{PENDING:'На проверке',ONLINE:'На линии',FREE:'Свободны',BLOCKED:'Заблокированы'}:{BLOCKED:'Заблокированы'}
 const view=order?(filter==='ACTIVE'?'ACTIVE':'RECENT'):driver?(filter==='FREE'?'FREE':'DRIVERS'):'CLIENTS'
 const search=new URLSearchParams({view,page:index,term,filter:car?'VEHICLES':['ACTIVE','FREE'].includes(filter)?'':filter})
 if(person)search.set('person',person)
 const list=useData('overview?'+search,5000)
 useEffect(()=>{const timer=setTimeout(()=>{setTerm(q);setIndex(0)},300);return ()=>clearTimeout(timer)},[q])
 return <section className="admin-panel activity">
  <div className="desk-filters">
   <input type="search" maxLength={100} placeholder={!order && !driver?'Номер или имя':order?'Номер заказа, адрес или имя':'Номер, имя или автомобиль'} aria-label="Поиск" value={q} onChange={e=>setQ(e.target.value)}/>
   {!car && <select aria-label="Фильтр" value={filter} onChange={e=>{setFilter(e.target.value);setIndex(0)}}>
    <option value="">Все</option>{Object.entries(filters).map(([k,v])=><option key={k} value={k}>{v}</option>)}
   </select>}
  </div>
  {person && <a href={url('orders')}>Профиль №{person} · Снять фильтр ×</a>}
  {list.notice}
  {list.data && <>
   {!list.data.rows.length && <p>Записей нет</p>}
   {list.data.rows.map(r=><button className="record" key={r.id} onClick={()=>select(r)}>
    {car?<Photo id={r.id} type="car" label="Фото авто"/>:<small>№{r.id}</small>}
    <span><b>{order?[r.pickup,r.destination].filter(Boolean).join(' → ')||'Без адреса':car?r.brand+' '+r.model:r.name}</b>
    <small>{order?[stamp(r.createdAt),fares[r.tariff],r.driver].filter(Boolean).join(' · '):car?r.name+' · '+r.color:driver?[r.brand,r.model,r.plate].join(' '):'Пассажир'}</small></span>
    <span>{order?<>{r.price!=null && r.price+' сом'}<small>{r.status==='ASSIGNED' && r.arrivedAt?'Ожидает':state[r.status]}</small></>:car?r.plate:r.blocked?'Заблокирован':driver?r.review==='PENDING'?'На проверке':r.review==='REJECTED'?'Отклонён':r.online?'На линии':'Офлайн':'Активен'}</span>
    <Icon name="arrow" size={16}/></button>)}
   {(index>0 || list.data.more) && <div className="pages">
    <button disabled={!index} aria-label="Назад" onClick={()=>setIndex(index-1)}><Icon name="back"/></button>
    Страница {index+1}<button disabled={!list.data.more} aria-label="Вперёд" onClick={()=>setIndex(index+1)}><Icon name="arrow"/></button></div>}
  </>}
  {row && <Detail row={row} driver={driver} order={order} close={()=>select(null)} refresh={()=>{list.reload();reload()}}/>}
 </section>
}
const rateFields={base:'Подача, сом',km:'За километр, сом',minute:'За минуту, сом',economy:'Эконом ×',comfort:'Комфорт ×',business:'Бизнес ×'}
export function Editor({config,reload,fee=false,settings}){
 const [draft,set]=useState(null),[message,notify]=useState(''),[busy,lock]=useState(false)
 const fields=fee?{percent:'Комиссия сервиса, %'}:rateFields
 const value=draft??(fee?{percent:config.commission}:config.rates)
 return <form className="admin-panel" onSubmit={async e=>{
  e.preventDefault()
  if(!confirm('Применить изменения для новых '+(fee?'заказов':'расчётов')+'?'))return
  lock(true)
  try{
   await request('admin/'+(fee?'commission':'rates'),'PUT',Object.fromEntries(Object.entries(value).map(([k,v])=>[k,Number(v)])))
   notify('Изменения сохранены');reload();set(null)
  }catch(e){notify(e.message)}finally{lock(false)}
 }}>
  <h2>{fee?'Комиссия':'Стоимость поездки'}</h2>
  <div className="desk-inputs">{Object.keys(fields).map((k,i)=><label key={k}>{fields[k]}
   <input required type="number" step={fee?1:0.01} min={i>=3?0.1:k==='km'?0.01:0} max={fee?100:i>=3?10:i?1000:10000}
    value={value[k]} onChange={e=>{notify('');set({...value,[k]:e.target.value})}}/></label>)}</div>
  {fee?<p className="hint">Фиксируется при создании заказа. Прошлые поездки не меняются.</p>:settings && <Preview rates={value} timeFactor={settings.timeFactor} surge={settings.surge} dirty={!!draft}/>}
  <button className="primary" disabled={busy || !draft}>Сохранить</button>
  {message && <p role="status">{message}</p>}
 </form>
}

function Settings({setDense}){
 const [prefs,setPrefs]=useState({frequency,compact:!!initial.compact})
 const [error,setError]=useState('')
 function update(next){
  const options={...prefs,...next}
  try{
   localStorage.setItem(prefKey,JSON.stringify(options))
   setPrefs(options)
   setDense(options.compact)
   setError('')
  }catch{setError('Не удалось сохранить настройку в этом браузере.')}
 }
 const events=useData('events')
 return <div className="admin-grid">
  <section className="admin-panel"><h2>Рабочее место</h2><p>{name}</p><p>Доступ · Администратор</p>
    <p>Часовой пояс · Бишкек</p>
    <label className="desk-line">Обновление сводки, заказов и карты
     <select value={prefs.frequency} onChange={e=>update({frequency:Number(e.target.value)})}>
      {[5,10,30].map(n=><option key={n} value={n}>{n} сек</option>)}
     </select>
    </label>
    <label className="share-position"><input type="checkbox" checked={prefs.compact} onChange={e=>update({compact:e.target.checked})}/>Компактные списки</label>
    <p className="hint">Настройки сохраняются для вашего аккаунта в этом браузере.</p>
    {error && <p role="alert">{error}</p>}
    <button className="secondary" onClick={()=>document.getElementById('logout').requestSubmit()}>Завершить сеанс</button></section>
  <section className="admin-panel"><h2>Журнал действий</h2>{events.notice}
    {events.data?.length===0 && <p>Действий пока нет</p>}
    {events.data?.map(e=><div className="statement" key={e.id}>{e.description}<small>{stamp(e.recordedAt)} · {e.actor}</small></div>)}</section>
 </div>
}

export function Admin(){
 const [open,toggle]=useState(false)
 const [dense,setDense]=useState(!!initial.compact)
 const config=useData('config',page==='traffic'?3000:15000)
 const pricing=useData(page==='pricing'?'settings':null,3000)
 const main=useData(['dashboard','traffic'].includes(page)?'overview?view=RECENT':null,page==='traffic'?3000:5000)
 const s=main.data?.settings
 const pending=config.data?.pending
 useEffect(()=>{
  document.title=pages[page][0]+' · WeyGo'
  const key=e=>{if(e.key==='Escape')toggle(false)}
  window.addEventListener('keydown',key)
  return ()=>window.removeEventListener('keydown',key)
 },[])
 return <div className={'desk'+(dense?' dense':'')+(open?' menu-open':'')}>
  {open && <button className="desk-mask" aria-label="Закрыть меню" onClick={()=>toggle(false)}/>}
  <aside aria-label="Навигация">
   <a className="desk-brand" href={url('dashboard')}>WeyGo <span>ADMIN</span></a>
   <nav>{Object.entries(pages).map(([id,[title,path]])=><React.Fragment key={id}>
    {['dashboard','drivers','finance','settings'].includes(id) && <small>{{dashboard:'Сервис',drivers:'Управление',finance:'Экономика',settings:'Система'}[id]}</small>}
    <a href={url(id)} aria-current={page===id?'page':undefined}>
     <svg viewBox="0 0 24 24" width="19" height="19" stroke="currentColor" strokeWidth="1.7" fill="none" strokeLinejoin="round" strokeLinecap="round" aria-hidden="true"><path d={path}/></svg>
     {title}{id==='drivers' && pending>0 && <b>{pending}</b>}
    </a></React.Fragment>)}</nav>
   <button onClick={()=>document.getElementById('logout').requestSubmit()}><Icon name="back"/>Выйти</button>
  </aside>
  <div className="desk-body">
   <div className="desk-top">
    <button aria-label="Меню" aria-expanded={open} onClick={()=>toggle(!open)}><Icon name="menu"/></button>
    <h1>{pages[page][0]}</h1>
    <a className="desk-bell" href={url('drivers?filter=PENDING')} aria-label={'Водители на проверке · '+(pending??'…')}>
     <svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true"><path d="M5 11a7 7 0 1 1 14 0l2 6H3zM9 20q3 4 6 0"/></svg>
     {pending>0 && <b>{pending}</b>}</a>
    <a className="desk-user" href={url('settings')}><Icon name="person"/><span>{name}<small>Администратор</small></span></a>
   </div>
   {config.notice}{main.notice}{pricing.notice}
   {page==='dashboard' && s && <>
    <div className="metrics">{[[s.freeDrivers,'Свободны на линии','drivers?filter=FREE'],[s.activeOrders,'Активные заказы','orders?filter=ACTIVE'],[main.data.drivers,'Водители','drivers'],[main.data.clients,'Пассажиры','passengers']].map(([n,title,key])=>
      <button key={key} onClick={()=>location.assign(url(key))}><span>{title}<Icon name="arrow" size={16}/></span><strong>{n}</strong></button>)}</div>
    <Reports home/>
    <section className="admin-panel"><div className="desk-line"><h2>Последние заказы</h2><a href={url('orders')}>Все →</a></div>
    {!main.data.rows.length && <p>Заказов пока нет</p>}
    {main.data.rows.slice(0,5).map(r=><a className="record" key={r.id} href={url('orders?q='+r.id)}><small>№{r.id}</small><b>{r.pickup||'Без адреса'} → {r.destination}</b><span>{state[r.status]}</span><Icon name="arrow" size={16}/></a>)}</section>
   </>}
   {['orders','vehicles','drivers','passengers'].includes(page) && <Directory reload={config.reload}/>}
   {page==='map' && <Fleet initial={Number(params.get('order'))}/>}
   {page==='traffic' && s && <Traffic data={main.data} rates={config.data?.rates} reload={main.reload}/>}
   {page==='pricing' && config.data && <Editor settings={pricing.data} config={config.data} reload={config.reload}/>}
   {['finance','analytics'].includes(page) && <Reports finance={page==='finance'} config={config}/>}
   {page==='settings' && <Settings setDense={setDense}/>}
  </div>
 </div>
}
