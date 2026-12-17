import React, { useEffect, useRef, useState } from 'react'
import { locations, photon, photonURL, searchMore } from './geo.js'

export default function Address({ index, point, active, disabled, activate, edit, choose, caption }) {
  const title = caption || (index ? 'Куда' : 'Откуда')
  const input = useRef(null)
  const [focused, setFocused] = useState(false)
  const [options, setOptions] = useState([])
  const [busy, setBusy] = useState(false)
  const [searched, setSearched] = useState(false)
  const [cursor, setCursor] = useState(-1)
  const pending = useRef(null)
  const query = point?.text?.trim() || ''
  const open = focused && active && !disabled && query.length >= 2
  const listId = 'places-' + index

  async function search(extra) {
    pending.current?.abort()
    const controller = new AbortController()
    pending.current = controller
    const { signal } = controller
    setBusy(true)
    setCursor(-1)
    try {
      const found = extra ? await searchMore(query, signal) : locations(await photon(photonURL(query), signal))
      const unique = found.filter((place, i) => found.findIndex(p => p.label === place.label) === i)
      if (!signal.aborted) setOptions(previous => extra && !unique.length ? previous : unique)
    } catch {
      if (!signal.aborted && !extra) setOptions([])
    } finally {
      if (!signal.aborted) { setBusy(false); setSearched(extra) }
    }
  }

  const debounce = useRef(null)
  useEffect(() => {
    setCursor(-1)
    setOptions([])
    setSearched(false)
    setBusy(open)
    if (!open) return
    debounce.current = setTimeout(() => search(false), 400)
    return () => { clearTimeout(debounce.current); pending.current?.abort() }
  }, [query, open])

  function more() {
    clearTimeout(debounce.current)
    search(true)
  }

  function select(option) {
    choose(index, option)
    input.current.blur()
  }
  function keys(e) {
    if (e.key === 'Escape') input.current.blur()
    if (!open) return
    if (options.length && ['ArrowDown', 'ArrowUp'].includes(e.key)) {
      e.preventDefault()
      const next = e.key === 'ArrowDown' ? (cursor + 1) % options.length :
        cursor <= 0 ? options.length - 1 : cursor - 1
      setCursor(next)
      document.getElementById(listId + '-' + next)?.scrollIntoView({ block: 'nearest' })
    }
    if (e.key === 'Enter') {
      e.preventDefault()
      if (cursor >= 0 && options[cursor]) select(options[cursor])
      else if (!searched && (!options.length || needsHouse)) more()
      else if (options.length) select(options[0])
    }
  }
  const number = query.match(/\d+[а-яa-z]?(?:\/\d+)?$/i)?.[0]
  const needsHouse = number && !options.some(p => p.label.toLowerCase().split(/[ ,]+/).includes(number.toLowerCase()))
  return <div className={'address' + (active && !disabled ? ' picking' : '')}>
    <span className="letter" aria-hidden="true">{caption ? caption[0] : index ? 'Б' : 'А'}</span>
    <input ref={input} aria-label={title} placeholder={title} maxLength={160} autoComplete="off"
      role="combobox" aria-autocomplete="list" aria-expanded={open} aria-controls={open ? listId : undefined}
      aria-activedescendant={cursor >= 0 ? listId + '-' + cursor : undefined}
      value={point?.pending ? 'Ищем адрес…' : point?.label ?? point?.text ?? ''} disabled={disabled}
      onFocus={e => { setFocused(true); activate(index); if (point?.label) e.target.select() }}
      onBlur={() => setFocused(false)} onKeyDown={keys}
      onChange={e => edit(index, e.target.value ? { text: e.target.value } : null)}/>
    {point && !disabled && <button type="button" className="remove" aria-label={'Очистить поле «' + title + '»'}
      onClick={() => { edit(index, null); input.current.focus() }}>×</button>}
    {open && <div className="suggestions" onMouseDown={e => e.preventDefault()}>
      <div role="listbox" id={listId} aria-label={title}>
        {options.map((p, i) => <button type="button" role="option" aria-selected={i === cursor}
          key={i} id={listId + '-' + i} tabIndex={-1} onClick={() => select(p)}>{p.label}</button>)}
      </div>
      {busy ? <p role="status">Ищем адрес…</p> : !searched ?
        <button type="button" className="more" tabIndex={-1} onClick={more}>Найти «{query}» по полному адресу</button> :
        !options.length && <p role="status">Ничего не найдено. Укажите точку на карте.</p>}
    </div>}
  </div>
}
