if (window.isSecureContext && 'serviceWorker' in navigator) {
    navigator.serviceWorker.register('/sw.js').catch(error => console.warn('WeyGo PWA', error))
    const button = document.querySelector('#install-app')
    const standalone = matchMedia('(display-mode: standalone)')
    if (button && !standalone.matches && !navigator.standalone) {
        const tips = document.querySelector('#install-help')
        let promptEvent
        const ios = /iPhone|iPad|iPod/.test(navigator.userAgent)
            || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1)
        if (ios) button.hidden = false
        window.addEventListener('beforeinstallprompt', event => {
            event.preventDefault()
            promptEvent = event
            button.hidden = false
        })
        button.onclick = async () => {
            if (!promptEvent) {
                tips.hidden = !tips.hidden
                button.setAttribute('aria-expanded', String(!tips.hidden))
                return
            }
            const event = promptEvent
            promptEvent = null
            button.hidden = true
            await event.prompt()
        }
        window.addEventListener('appinstalled', () => {
            button.hidden = tips.hidden = true
            promptEvent = null
        })
    }
}
