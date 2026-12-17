import React from 'react'
import { createRoot } from 'react-dom/client'
import { Admin } from './src/Admin.jsx'
import Driver from './src/Driver.jsx'
import Trip from './src/Trip.jsx'

const root = document.getElementById('ride-app')
const Component = { ADMIN: Admin, DRIVER: Driver, CLIENT: Trip }[root.dataset.role]
if (Component) createRoot(root).render(React.createElement(Component))
