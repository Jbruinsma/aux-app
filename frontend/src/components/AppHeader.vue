<template>
  <header class="top">
    <div class="topin">
      <router-link class="logo" :to="loggedIn ? { name: 'Dashboard' } : '/'">Aux</router-link>

      <!-- In the header on desktop, a tab bar along the bottom on phones. Guests are sent to log in -->
      <nav v-if="!loggedIn || userStore.onboarded" class="tab-bar" aria-label="Main">
        <router-link
          v-for="item in NAV"
          :key="item.name"
          :to="loggedIn ? `/${item.name.toLowerCase()}` : '/login'"
          :class="{ active: loggedIn && (route.name === item.name || route.meta?.nav === item.name) }"
        >
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"
               stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path :d="item.icon" />
          </svg>
          {{ item.name }}
        </router-link>
      </nav>

      <div class="actions">
        <template v-if="loggedIn && userStore.onboarded">
          <a
            :href="`/settings/${username}`"
            class="icon-link"
            :class="{ active: route.name === 'Settings' }"
            title="Settings"
            aria-label="Settings"
            @click.prevent="rerouteToSettings()"
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"
                 stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z" />
              <circle cx="12" cy="12" r="3" />
            </svg>
          </a>
          <NotificationBell />
          <a
            :href="`/${username}`"
            class="avatar-link"
            :class="{ active: onOwnProfile }"
            title="Your profile"
            aria-label="Your profile"
            @click.prevent="rerouteToPublicProfile()"
          >
            <img v-if="avatarUrl" :src="avatarUrl" alt="" loading="lazy" decoding="async" />
            <span v-else aria-hidden="true">{{ username.charAt(0).toUpperCase() }}</span>
          </a>
        </template>
        <button v-if="loggedIn" class="btn text" @click="logOut">Log out</button>
        <template v-else>
          <router-link to="/login" class="btn text">Log in</router-link>
          <router-link to="/register" class="btn secondary">Sign up</router-link>
        </template>
      </div>
    </div>
  </header>
</template>

<script setup>
import { useNotificationStore } from '@/stores/notification.js'

import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import NotificationBell from '@/components/NotificationBell.vue'
import { useUserStore } from '@/stores/user.js'
import { useMusicStore } from '@/stores/music.js'
import { resolveCoverURL } from '@/utils/display.js'
import { rerouteToPublicProfile, rerouteToSettings } from '@/utils/reroutes.js'

// Icons are Lucide outlines, each as one path
const NAV = [
  { name: 'Music', icon: 'M9 18V5l12-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0ZM21 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z' },
  { name: 'Discover', icon: 'M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0ZM16.2 7.8l-2.1 6.3-6.3 2.1 2.1-6.3z' },
  { name: 'Explore', icon: 'M19 11a8 8 0 1 1-16 0 8 8 0 0 1 16 0ZM21 21l-4.3-4.3' },
  { name: 'Friends', icon: 'M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M13 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM22 21v-2a4 4 0 0 0-3-3.9M16 3.1a4 4 0 0 1 0 7.8' },
  { name: 'Charts', icon: 'M6 20v-6M12 20V4M18 20V10' },
]

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const notification = useNotificationStore()
const musicStore = useMusicStore()

const loggedIn = computed(() => userStore.loggedIn && !!userStore.userData?.username)
const username = computed(() => userStore.userData?.username ?? '')
const avatarUrl = computed(() => {
  const url = userStore.userData?.profilePictureUrl
  return url ? resolveCoverURL(url) : ''
})
const onOwnProfile = computed(() => route.name === 'Profile' && route.params.username === username.value)

async function logOut() {
  musicStore.saveLastPlayback(userStore.userData?.username)
  userStore.logout()
  notification.success('You are logged out.')
  await router.push('/')
}
</script>

<style scoped>
.top { background: var(--surface); border-bottom: 1px solid var(--line); padding-top: env(safe-area-inset-top, 0px); position: sticky; top: 0; z-index: 5; }
.topin { align-items: center; display: flex; gap: var(--space-6); min-height: calc(var(--header-height) - 1px); padding: var(--space-3) var(--page-gutter); }
.logo { color: var(--primary); font: 800 24px/1 var(--font-sans); letter-spacing: -0.02em; margin-right: auto; text-decoration: none; }
[data-theme='dark'] .logo { color: var(--link); }
nav { align-self: stretch; display: flex; gap: var(--space-6); margin: calc(-1 * var(--space-3)) 0; }
nav a { align-items: center; color: var(--ink-muted); display: flex; font: 600 14px/20px var(--font-sans); gap: var(--space-2); position: relative; text-decoration: none; white-space: nowrap; }
/* The bar under a link grows from its middle outwards, slowly */
nav a::after { background: var(--primary); bottom: 0; content: ''; height: 3px; left: 0; position: absolute; right: 0; transform: scaleX(0); transform-origin: center; transition: transform 700ms var(--ease); }
nav a:hover { color: var(--ink); }
nav a:hover::after, nav a.active::after { transform: scaleX(1); }
nav a.active { color: var(--link); }
nav a:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: -2px; }
.actions { align-items: center; border-left: 1px solid var(--line); display: flex; gap: var(--space-2); padding-left: var(--space-4); }
.icon-link { display: grid; place-items: center; width: 36px; height: 36px; border-radius: var(--radius-pill); color: var(--ink-muted); }
.icon-link:hover { color: var(--ink); background: var(--surface-alt); }
.icon-link.active { color: var(--link); }
.avatar-link { display: grid; place-items: center; width: 32px; height: 32px; border-radius: var(--radius-pill); overflow: hidden; background: var(--primary); color: var(--on-primary); font: 700 14px/1 var(--font-sans); text-decoration: none; box-shadow: 0 0 0 2px var(--surface), 0 0 0 3px transparent; }
.avatar-link img { width: 100%; height: 100%; object-fit: cover; }
.avatar-link:hover { box-shadow: 0 0 0 2px var(--surface), 0 0 0 3px var(--line-strong); }
.avatar-link.active { box-shadow: 0 0 0 2px var(--surface), 0 0 0 4px var(--primary); }
@media (prefers-reduced-motion: reduce) {
  nav a::after { transition: none; }
}
/* No room for the icons beside the labels in a narrow window */
@media (min-width: 721px) and (max-width: 920px) {
  .topin, nav { gap: var(--space-4); }
  nav svg { display: none; }
}
@media (max-width: 720px) {
  .topin { gap: var(--space-3); min-height: 0; }
  nav { background: var(--surface); border-top: 1px solid var(--line); bottom: 0; display: grid; gap: 0; grid-template-columns: repeat(5, 1fr); height: var(--tab-bar-space); left: 0; margin: 0; padding-bottom: env(safe-area-inset-bottom, 0px); position: fixed; right: 0; }
  nav a { flex-direction: column; font: 600 12px/16px var(--font-sans); gap: var(--space-1); justify-content: center; }
  nav a::after { display: none; }
  .actions { border-left: 0; padding-left: 0; }
}
</style>
