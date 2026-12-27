import axios from 'axios'

/** Uses relative URLs. In development Vite forwards them to the backend. */
export const http = axios.create({ timeout: 10_000 })
