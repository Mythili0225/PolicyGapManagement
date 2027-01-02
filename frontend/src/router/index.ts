import { isAxiosError } from 'axios'
import { createRouter, createWebHistory } from 'vue-router'

import { http } from '@/services/http'
import { useSessionStore } from '@/stores/session'
import ApprovalView from '@/views/ApprovalView.vue'
import AssignmentView from '@/views/AssignmentView.vue'
import DashboardView from '@/views/DashboardView.vue'
import DeviceView from '@/views/DeviceView.vue'
import GapView from '@/views/GapView.vue'
import RequirementsView from '@/views/RequirementsView.vue'
import SignInView from '@/views/SignInView.vue'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  scrollBehavior: (_to, _from, saved) => saved ?? { top: 0 },
  routes: [
    { path: '/login', name: 'login', component: SignInView },
    { path: '/home', name: 'home', component: DashboardView, meta: { menu: true } },
    // S03 to S08 show the review in the address, so a reload or a saved link opens the same one.
    {
      path: '/projects/:reviewId',
      name: 'projects',
      component: AssignmentView,
      props: true,
      meta: { menu: true },
    },
    {
      path: '/requirements/:reviewId',
      name: 'requirements',
      component: RequirementsView,
      props: true,
      meta: { menu: true },
    },
    {
      path: '/devices/:reviewId',
      name: 'devices',
      component: DeviceView,
      props: true,
      meta: { menu: true },
    },
    {
      path: '/gaps/:reviewId',
      name: 'gaps',
      component: GapView,
      props: true,
      meta: { menu: true },
    },
    {
      path: '/approval/:reviewId',
      name: 'approval',
      component: ApprovalView,
      props: true,
      meta: { menu: true },
    },
    // Connection check for developers. Not part of the production build.
    ...(import.meta.env.DEV
      ? [
          {
            path: '/setup',
            name: 'setup',
            component: () => import('@/views/InitializationView.vue'),
          },
        ]
      : []),
    { path: '/:path(.*)*', redirect: '/home' },
  ],
})

/** Every route except these two needs a signed-in officer. The backend also checks each request itself. */
router.beforeEach(async (to) => {
  if (to.name === 'setup') return true
  const session = useSessionStore()
  if (to.name === 'login') {
    if (!session.csrfToken && !session.failure) await session.refresh()
    return session.officer ? { name: 'home' } : true
  }
  await session.refresh()
  return session.officer ? true : { name: 'login' }
})

// Any call that finds the session expired leads back to the sign-in screen.
http.interceptors.response.use(undefined, async (error: unknown) => {
  if (isAxiosError(error) && error.response?.status === 401) {
    const session = useSessionStore()
    // Not while signing in or out, where 401 has its own meaning.
    if (session.officer && !session.pending) {
      session.expire()
      await router.replace({ name: 'login' })
    }
  }
  throw error
})

export default router
