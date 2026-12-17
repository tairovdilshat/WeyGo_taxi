import React,{useEffect,useRef,useState} from 'react'
import {createPortal} from 'react-dom'
import {Icon,Skeleton} from './RideUI.jsx'
import Address from './Address.jsx'
import {request} from './api.js'
import {fares,km} from './motion.js'

export const paymentName=value=>value==='CARD'?'Карта · демо':'Наличные'
export function Payment({value,onChange,disabled}){
  return <div className="pay-choice" role="group" aria-label="Способ оплаты">
    {['CASH','CARD'].map(key=><button key={key} type="button" disabled={disabled}
      aria-pressed={value===key} onClick={()=>onChange(key)}>{paymentName(key)}</button>)}
  </div>
}

function History({repeat}){
  const [list,setList]=useState(null)
  const [page,setPage]=useState(0)
  const [error,setError]=useState('')
  useEffect(()=>{
    const c=new AbortController()
    setList(null)
    setError('')
    request('client/history?page='+page,'GET',undefined,c.signal)
      .then(data=>{if(!c.signal.aborted)setList(data)})
      .catch(e=>{if(!c.signal.aborted)setError(e.message)})
    return ()=>c.abort()
  },[page])
  return <div>
    {error || (!list?<Skeleton label="Загружаем историю"/>:!list.items.length?'Поездок пока нет':null)}
    {list?.items.map(r=><article key={r.id} className="past-trip">
      <small>{r.createdAt && new Date(r.createdAt).toLocaleDateString('ru-RU')} · №{r.id}</small>
      <strong>{r.pickup} → {r.destination}</strong>
      <span>{fares[r.tariff]} · {km(r.meters)} · {Math.ceil((r.elapsedSeconds||r.seconds)/60)} мин</span>
      {r.status==='CANCELLED'?<b>Отменён</b>:<b>{r.price} сом · {paymentName(r.payment)} {r.rating && ' · '+r.rating+' ★'}</b>}
      {repeat && <button className="secondary" onClick={()=>repeat(r)}>Повторить маршрут</button>}
    </article>)}
    {page>0 && <button className="secondary" onClick={()=>setPage(page-1)}>Новее</button>}
    {list?.more && <button className="secondary" onClick={()=>setPage(page+1)}>Раньше</button>}
  </div>
}

const pages={profile:'Профиль',places:'Избранные адреса',payment:'Оплата',history:'Мои поездки',password:'Смена пароля'}
const icons={profile:'person',places:'pin',payment:'wallet',history:'clock',password:'settings'}
export default function PassengerMenu({account,saved,repeat,points=[]}){
  const dialog=useRef(null)
  const [page,setPage]=useState('')
  const [draft,setDraft]=useState(null)
  const [busy,setBusy]=useState(false)
  const [note,setNote]=useState('')
  const host=document.getElementById('passenger-menu')
  function go(key){
    setPage(key)
    setNote('')
    setDraft(account)
    dialog.current.scrollTop=0
  }
  async function open(){
    go('')
    dialog.current.showModal()
    if(!account){
      try{saved(await request('client/account'))}catch(e){setNote(e.message)}
    }
  }
  async function submit(e){
    e.preventDefault()
    const password=page==='password'
    if(page==='places' && [draft.home,draft.work].some(p=>p && !p.label)){
      setNote('Выберите адрес из подсказок или очистите поле.')
      return
    }
    setBusy(true)
    try{
      if(password)await request('client/account/password','PUT',Object.fromEntries(new FormData(e.target)))
      else {
        const {name,payment,home,work}=draft
        saved(await request('client/account','PUT',{name,payment,home,work}))
      }
      go('')
      setNote(password?'Пароль изменён':'Изменения сохранены')
    }catch(err){setNote(err.message)}
    finally{setBusy(false)}
  }
  return <>
    {createPortal(<button className="hamburger" aria-label="Профиль пассажира" onClick={open}><Icon name="person"/></button>,host)}
    <dialog className="driver-drawer passenger-drawer" aria-label="Кабинет пассажира" ref={dialog}
      onClose={()=>setPage('')} onClick={e=>{if(e.target===dialog.current)dialog.current.close()}}>
      <div key={page} className="drawer-view">
        <div className="drawer-header">
          {page && <button disabled={busy} aria-label="Назад" onClick={()=>go('')}><Icon name="back"/></button>}
          <h2>{pages[page]||'Мой кабинет'}</h2>
          <button aria-label="Закрыть" onClick={()=>dialog.current.close()}><Icon name="close"/></button>
        </div>
        {!account && !note?<Skeleton/>:!page?<><div className="account-name"><strong>{account?.name||host.dataset.name}</strong><small>{account?.phone}</small></div>
          <nav>{Object.entries(pages).map(([key,label])=><button key={key} disabled={!account || busy} onClick={()=>go(key)}>
            <Icon name={icons[key]}/>{label}<Icon name="arrow" size={16}/></button>)}</nav>
          <button className="secondary" onClick={()=>document.getElementById('logout').requestSubmit()}>Выйти</button></>:
        page==='history'?<History repeat={repeat && (r=>{dialog.current.close();repeat(r)})}/>:
        <form className="account-form" onSubmit={submit}>
          {page==='profile' && <><label>Имя<input required minLength={2} maxLength={120} value={draft.name}
            onChange={e=>setDraft({...draft,name:e.target.value})}/></label><span>Телефон · {draft.phone}</span></>}
          {page==='password' && <><label>Текущий пароль<input name="current" type="password" autoComplete="current-password" required/></label>
            <label>Новый пароль<input name="next" minLength={8} maxLength={72} type="password" autoComplete="new-password" required/></label></>}
          {page==='payment' && <><strong>Для новых заказов</strong>
            <Payment value={draft.payment} onChange={payment=>setDraft({...draft,payment})}/>
            <small>Карта работает в деморежиме. Деньги не списываются.</small></>}
          {page==='places' && ['home','work'].map((key,i)=>{
            const set=(_,p)=>setDraft({...draft,[key]:p && (p.label?{label:p.label,lat:p.lat,lon:p.lon}:p)})
            const caption=i?'Работа':'Дом'
            return <div key={key}><h3>{caption}</h3>
              <Address index={i+2} caption={caption} point={draft[key]} active activate={()=>{}} edit={set} choose={set}/>
              <div className="place-actions">{points.map((p,n)=>p?.label && !p.pending &&
                <button type="button" key={n} onClick={()=>set(n,p)}>Из точки {n?'Б':'А'}</button>)}</div>
            </div>
          })}
          <button className="primary" disabled={busy}>{busy?'Сохраняем…':'Сохранить'}</button>
        </form>}
        {note && <p role="status">{note}</p>}
      </div>
    </dialog>
  </>
}
