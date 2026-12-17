export async function request(url, method = 'GET', data, signal, retry = true) {
  const headers = { Accept: 'application/json' }
  if (method !== 'GET') {
    const meta = name => document.querySelector('meta[name="' + name + '"]').content
    headers[meta('csrf-header')] = meta('csrf-token')
    headers['Content-Type'] = 'application/json'
  }
  let response
  try {
    response = await fetch('/api/' + url, { method, headers, signal, credentials: 'same-origin', cache: 'no-store', body: JSON.stringify(data) })
  } catch (error) {
    if (signal?.aborted) throw error
    throw new Error('Нет связи с WeyGo. Повторите попытку.')
  }
  if (response.status === 401) throw new Error('Войдите в аккаунт заново.')
  if (response.status === 403) {
    if (retry) {
      const check = await fetch('/api/session', { credentials:'same-origin', cache:'no-store', signal })
      if ([401,403].includes(check.status)) throw new Error('Войдите в аккаунт заново.')
      if (!check.ok) throw new Error('Не удалось проверить доступ. Попробуйте ещё раз.')
      const session = await check.json()
      if (String(session.id) !== document.querySelector('meta[name="account-id"]').content)
        throw new Error('Аккаунт изменился. Обновите страницу.')
      if (method !== 'GET') {
        document.querySelector('meta[name="csrf-token"]').content = session.token
        const hidden = document.querySelector('.account input[name="_csrf"]')
        if (hidden) hidden.value = session.token
        return request(url, method, data, signal, false)
      }
    }
    throw new Error('Для этого действия нет доступа. Проверьте выбранную роль.')
  }
  if (response.status===409 && url.startsWith('admin/')) throw new Error('Действие недоступно. Проверьте статус поездки и профиль.')
  if (response.status === 409) throw Object.assign(new Error(url.startsWith('driver/') || url.endsWith('/cancel') ?
    'Заявка уже изменилась. Проверьте текущий статус.' : 'Расчёт устарел. Обновите цену и подтвердите заказ.'), { status: 409 })
  if (response.status===400 && url==='client/account/password') throw new Error('Проверьте текущий пароль. Новый должен отличаться и содержать минимум 8 символов.')
  if (response.status===400 && url==='client/account') throw new Error('Проверьте имя и выбранные адреса.')
  if (response.status===400 && url.includes('/trips/')) throw new Error('Проверьте данные поездки.')
  if (response.status === 400 && url.startsWith('admin/')) throw Object.assign(new Error('Проверьте параметры расчёта.'),{status:400})
  if (response.status === 400 && url === 'client/rides') throw new Error('Проверьте адреса и пересчитайте поездку.')
  if (response.status === 400) throw new Error('Проверьте параметры и выберите две разные точки.')
  if (!response.ok) throw new Error('Не удалось получить ответ. Повторите попытку.')
  return response.json()
}
