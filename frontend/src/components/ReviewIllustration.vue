<!-- The illustration of the approved mockup. -->
<template>
  <svg viewBox="0 0 290 195" fill="none" aria-hidden="true">
    <circle cx="145" cy="98" r="88" stroke="#fff" opacity=".16" stroke-dasharray="4 5" />
    <circle cx="145" cy="98" r="70" fill="#9dfff7" opacity=".09" />
    <g transform="rotate(-10 143 90)">
      <rect x="74" y="34" width="118" height="140" rx="10" fill="#69c9be" />
    </g>
    <rect x="94" y="23" width="117" height="144" rx="10" fill="white" />
    <path d="M113 46h65" stroke="#234454" stroke-width="7" stroke-linecap="round" />
    <g v-for="y in [66, 94, 122]" :key="y" :transform="`translate(112 ${y})`">
      <rect width="16" height="16" rx="4" fill="#cdf4e6" />
      <path d="m3 7 4 4 6-7" stroke="#008477" stroke-width="2" />
      <path d="M26 5h51M26 12h32" stroke="#b1c9cc" stroke-width="4" stroke-linecap="round" />
    </g>
    <path
      fill="#0b4656"
      stroke="#8ce7d7"
      stroke-width="3"
      d="M204 90l37 14v25q0 31-37 48-37-17-37-48v-25Z"
    />
    <path
      d="m187 130 12 12 22-25"
      stroke="#91f5d4"
      stroke-width="6"
      stroke-linecap="round"
      stroke-linejoin="round"
    />
  </svg>
</template>
