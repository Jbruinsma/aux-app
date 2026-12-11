<template>
  <footer class="foot">
    <div class="footin">
      <div class="top">
        <div class="brand">
          <router-link class="wordmark" to="/music">Aux</router-link>
          <p>Share your music and hear what your friends are playing.</p>
          <a class="github" :href="REPO_URL" target="_blank" rel="noopener">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 22v-4a4.8 4.8 0 0 0-1-3.5c3 0 6-2 6-5.5.08-1.25-.27-2.48-1-3.5.28-1.15.28-2.35 0-3.5 0 0-1 0-3 1.5-2.64-.5-5.36-.5-8 0C6 2 5 2 5 2c-.3 1.15-.3 2.35 0 3.5A5.4 5.4 0 0 0 4 9c0 3.5 3 5.5 6 5.5-.39.49-.68 1.05-.85 1.65S8.93 17.38 9 18v4" /><path d="M9 18c-4.51 2-5-2-7-2" /></svg>
            GitHub
          </a>
        </div>
        <nav class="col" aria-label="Listen">
          <h2>Listen</h2>
          <ul>
            <li v-for="page in PAGES" :key="page.name"><router-link :to="{ name: page.name }">{{ page.label }}</router-link></li>
          </ul>
        </nav>
        <nav class="col" aria-label="Account">
          <h2>Account</h2>
          <ul v-if="loggedIn">
            <li><router-link :to="{ name: 'Profile', params: { username } }">Your Profile</router-link></li>
            <li><router-link :to="{ name: 'Settings', params: { username } }">Settings</router-link></li>
          </ul>
          <ul v-else>
            <li><router-link to="/login">Log In</router-link></li>
            <li><router-link to="/register">Sign Up</router-link></li>
          </ul>
        </nav>
        <nav class="col" aria-label="Help">
          <h2>Help</h2>
          <ul>
            <li><a :href="`${REPO_URL}#readme`" target="_blank" rel="noopener">Getting Started</a></li>
            <li><a :href="`${REPO_URL}/issues/new`" target="_blank" rel="noopener">Report a Problem</a></li>
            <li><a :href="`${REPO_URL}/issues`" target="_blank" rel="noopener">Known Issues</a></li>
          </ul>
        </nav>
      </div>
      <div class="legal">
        <div>
          <p>© {{ year }} Aux · Built for CSCI 318, Fall 27'</p>
          <p class="team">
            Made by
            <template v-for="(member, index) in TEAM" :key="member.name"><a :href="member.github" target="_blank" rel="noopener noreferrer">{{ member.name }}</a>{{ nameSeparator(index, TEAM.length) }}</template>
          </p>
        </div>
        <a class="jb" href="https://justinabruinsma.com" target="_blank" rel="noopener" aria-label="Justin Bruinsma's website">JB</a>
      </div>
    </div>
  </footer>
</template>

<script setup>
import { computed } from 'vue'
import { useUserStore } from '@/stores/user.js'
import { nameSeparator } from '@/utils/matches.js'

const REPO_URL = 'https://github.com/Jbruinsma/aux-app'
const PAGES = [
  { name: 'Dashboard', label: 'Music' },
  { name: 'Discover', label: 'Discover' },
  { name: 'Explore', label: 'Explore' },
  { name: 'Friends', label: 'Friends' },
  { name: 'Charts', label: 'Charts' },
]
const TEAM = [
  { name: 'Justin', github: 'https://github.com/Jbruinsma' },
  { name: 'Mo', github: 'https://github.com/fwmo' },
  { name: 'RJ', github: 'https://github.com/Arjay05Rai' },
]

const userStore = useUserStore()
const username = computed(() => userStore.userData?.username)
const loggedIn = computed(() => userStore.loggedIn && !!username.value)
const year = new Date().getFullYear()
</script>

<style scoped>
.foot { background: var(--surface-alt); border-top: 1px solid var(--line); }
.footin { padding: var(--space-8) var(--page-gutter) var(--space-6); }
.top { display: grid; gap: var(--space-8); grid-template-columns: 2fr repeat(3, minmax(0, 1fr)); }
.brand { align-items: flex-start; display: flex; flex-direction: column; gap: var(--space-3); }
.wordmark { color: var(--link); font: 800 28px/34px var(--font-sans); }
p { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); margin: 0; }
.brand p { max-width: 260px; }
h2 { color: var(--ink); font: 700 14px/20px var(--font-sans); margin: 0 0 var(--space-3); }
ul { display: flex; flex-direction: column; gap: var(--space-2); list-style: none; margin: 0; padding: 0; }
li { color: var(--ink-muted); font: 500 14px/20px var(--font-sans); }
a { text-decoration: none; }
.top ul a { color: var(--ink-muted); }
.top ul a:hover { color: var(--link); text-decoration: underline; }
a:focus-visible { outline: 2px solid var(--focus-ring); outline-offset: 2px; }
.wordmark:hover { text-decoration: none; }
.brand .github { align-items: center; border: 1px solid var(--line-strong); border-radius: var(--radius-sm); color: var(--ink); display: inline-flex; font: 600 14px/20px var(--font-sans); gap: var(--space-2); padding: var(--space-2) var(--space-3); }
.brand .github:hover { background: var(--surface); color: var(--ink); text-decoration: none; }
.github svg { fill: none; height: 20px; stroke: currentColor; stroke-linecap: round; stroke-linejoin: round; stroke-width: 2; width: 20px; }
.legal { align-items: center; border-top: 1px solid var(--line); display: flex; gap: var(--space-4); justify-content: space-between; margin-top: var(--space-8); padding-top: var(--space-4); }
.legal p { font-size: 12px; line-height: 20px; }
.team a { color: var(--link); font-weight: 600; }
/* Justin's logo: silver on dark. Silver is too faint on a light page, so it's drawn in ink there */
.legal .jb { --jb: var(--ink); border: 2px solid var(--jb); color: var(--jb); flex: none; font: 400 24px/normal 'Instrument Serif', serif; letter-spacing: 0.1em; padding: 0.3rem 0.8rem; transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1); }
.legal .jb:hover { background: var(--jb); box-shadow: 0 0 20px rgba(192, 192, 192, 0.15); color: var(--surface-alt); text-decoration: none; }
[data-theme='dark'] .legal .jb { --jb: #c0c0c0; }
/* Leaves the corner to the button that hides the player */
@media (min-width: 721px) {
  html.player-open .legal, html.player-collapsed .legal { padding-right: calc(36px + var(--space-4)); }
}
@media (max-width: 720px) {
  .top { gap: var(--space-6) var(--space-4); grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .brand { grid-column: 1 / -1; }
}
@media (prefers-reduced-motion: reduce) { .legal .jb { transition: none; } }
</style>
