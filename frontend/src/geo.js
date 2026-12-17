import { request } from './api.js'

export const center = [42.8746, 74.5698]
export const mapPoint = ({ lat, lng }) => ({ lat, lon: lng })

export function currentPosition(geolocation) {
  return new Promise((resolve, reject) => {
    const unavailable = () => reject(new Error('Не удалось определить ваше место. Выберите точку подачи вручную на карте.'))
    if (!geolocation) {
      return unavailable()
    }
    geolocation.getCurrentPosition(({ coords }) => {
      const { latitude: lat, longitude: lon, accuracy } = coords
      if (!Number.isFinite(lat) || !Number.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) {
        return unavailable()
      }
      resolve({ lat, lon, accuracy, label: 'Моё местоположение' })
    }, ({ code }) => {
      const reason = code === 1 ? 'Доступ к местоположению запрещён.' :
        code === 3 ? 'Не успели определить ваше место.' : 'Не удалось определить местоположение.'
      reject(new Error(reason + ' Выберите точку подачи вручную на карте.'))
    }, { enableHighAccuracy: true, timeout: 12000, maximumAge: 30000 })
  })
}

export const basemapURL = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png'

export function photonURL(query) {
  const params = new URLSearchParams({ q: query.trim(), lat: center[0], lon: center[1],
    bbox: '74.30,42.65,74.85,43.05', limit: 6, lang: 'default' })
  return 'https://photon.komoot.io/api/?' + params
}

const valid = (lat, lon) => Number.isFinite(lat) && Number.isFinite(lon) && Math.abs(lat) <= 90 && Math.abs(lon) <= 180

function place(lat, lon, name, street, house, city, reverse) {
  if (!valid(lat, lon)) return null
  const address = [street, house].filter(Boolean).join(' ')
  const object = name && name !== street && name !== house && name !== city ? name : ''
  if (!street && !object && (reverse || !city)) return null
  const label = [...new Set([object, address, !reverse && city].filter(Boolean))].join(', ').slice(0, 300)
  return label ? { lat, lon, label, hasHouse: Boolean(house && street) } : null
}

export function locations(json, reverse = false) {
  return (json?.features ?? []).map(({ geometry, properties: p }) => {
    if (geometry?.type !== 'Point' || !p || !Array.isArray(geometry.coordinates)) return null
    const [lon, lat] = geometry.coordinates
    const street = p.street || (p.osm_key === 'highway' ? p.name : '')
    return place(lat, lon, p.name, street, p.housenumber, p.city || p.district || p.state, reverse)
  }).filter(Boolean)
}

export function osmPlaces(data, reverse = false) {
  return (Array.isArray(data) ? data : [data]).map(item => {
    if (!item?.lat || !item?.lon) return null
    const a = item.address || {}
    return place(Number(item.lat), Number(item.lon), item.name || a.amenity || a.shop || a.building,
      a.road || a.pedestrian || a.residential || a.footway, a.house_number, a.city || a.town || a.village, reverse)
  }).filter(Boolean)
}

export async function photon(url, signal) {
  const response = await fetch(url, { signal: AbortSignal.any([signal, AbortSignal.timeout(4000)]) })
  if (!response.ok) throw new Error('Поиск недоступен')
  return response.json()
}

export async function searchMore(query, signal) {
  return osmPlaces(await request('client/address', 'POST', { query: query.trim() }, signal))
}

// Keep the exact pickup coordinates even when the nearest building centre is offset.
export async function reverseAddress({ lat, lon }, signal) {
  const params = new URLSearchParams({ lat, lon, lang: 'default', radius: 0.08, limit: 5, distance_sort: true })
  const nearby = p => Math.hypot((p.lat - lat) * 111320, (p.lon - lon) * 111320 * Math.cos(lat * Math.PI / 180))
  let nearest
  try {
    const data = await photon('https://photon.komoot.io/reverse?' + params, signal)
    const results = locations(data, true).filter(p => nearby(p) <= 80)
    nearest = results.find(p => nearby(p) <= 35 && p.hasHouse) || results[0]
    if (nearest?.hasHouse) return nearest.label
  } catch { signal.throwIfAborted() }
  try {
    const data = await request('client/address', 'POST', { point: { lat, lon } }, signal)
    const match = osmPlaces(data, true).find(p => nearby(p) <= 100)
    if (match && (!nearest || match.hasHouse)) return match.label
  } catch { signal.throwIfAborted() }
  return nearest?.label || waypoint(lat, lon).label
}

export function waypoint(lat, lon) {
  return { lat, lon, label: 'Точка на карте (' + lat.toFixed(4) + ', ' + lon.toFixed(4) + ')' }
}

export const coordinates = p => [p.lat, p.lon]
export const timeCoefficient = level => (1 + (level - 1) / 10).toFixed(2)
export const surgeCoefficient = (factor, manual, multiplier) => (
  Math.min(300, Math.round(Math.round(factor*100) * (manual ? Math.round(multiplier*100) : 100) / 100)) / 100
).toFixed(2)
