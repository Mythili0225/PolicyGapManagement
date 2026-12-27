import { createRouter, createWebHistory } from 'vue-router'

import InitializationView from '@/views/InitializationView.vue'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    // Temporary. The sign-in screen (S01) replaces it.
    { path: '/', name: 'initialization', component: InitializationView },
    { path: '/:path(.*)*', redirect: '/' },
  ],
})

export default router
