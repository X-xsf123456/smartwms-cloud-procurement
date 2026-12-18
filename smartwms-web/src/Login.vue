<script setup lang="ts">
import { ref } from 'vue'
import { Layers3, ArrowRight, UserRound, LockKeyhole } from 'lucide-vue-next'
import { useRouter } from 'vue-router'
import { useSession } from './api'
const router = useRouter(),
  s = useSession(),
  username = ref(''),
  password = ref(''),
  busy = ref(false)
async function login() {
  if (busy.value || !username.value.trim() || !password.value) return
  busy.value = true
  try {
    await s.login(username.value.trim(), password.value)
    await router.replace('/dashboard')
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="login">
    <section class="scene">
      <div class="brand"><Layers3 :size="31" />SmartWMS</div>
      <div class="hero">
        <small>WAREHOUSE MANAGEMENT</small>
        <h1>智能仓库管理系统</h1>
        <p>连接采购、出入库与盘点，实时掌握每一件库存。</p>
      </div>
      <svg viewBox="0 0 670 420" class="drawing" aria-hidden="true">
        <defs>
          <linearGradient id="top" x2="1" y2="1">
            <stop stop-color="#fff" />
            <stop offset="1" stop-color="#b9d8ff" />
          </linearGradient>
          <g id="box">
            <path d="M0 0l30 -15 30 15 -30 15Z" fill="#ffda92" />
            <path d="M0 0v33l30 15V15" fill="#ffb155" />
            <path d="M60 0v33L30 48V15" fill="#df7842" />
            <path d="M12 -6l30 15v10l6 -3V6L18 -9" fill="#fff2c7" />
            <path d="M5 18l11 5v7l-11 -5" fill="#fff1d9" />
          </g>
          <g id="shelf">
            <path d="M0 0l143 72 74 -37L74 -37Z" fill="url(#top)" />
            <path d="M0 0v12l143 72V72" fill="#91baff" />
            <path d="M143 72v12l74 -37V35" fill="#578af1" />
          </g>
          <g id="rack">
            <path d="M74 -37v174l143 72V35" fill="#4473d8" />
            <use href="#shelf" y="160" />
            <use href="#box" x="28" y="124" />
            <use href="#box" x="94" y="157" />
            <use href="#shelf" y="80" />
            <use href="#box" x="28" y="44" />
            <use href="#box" x="94" y="77" />
            <use href="#shelf" />
            <path d="M4 3v178M143 73v178M214 38v176" stroke="#d7edff" stroke-width="8" />
          </g>
        </defs>
        <g stroke="#95c7ff" stroke-width="1" opacity=".27">
          <path
            v-for="i in 16"
            :key="i"
            :d="'M-100 ' + (i * 42 - 280) + 'l850 425 M-100 ' + (i * 42 + 120) + 'l850 -425'"
          />
        </g>
        <path d="M40 245l268 -134 313 157 -269 134Z" fill="#224dc4" stroke="#6698ff" stroke-width="2" />
        <path d="M40 234l268 -134 313 157 -269 134Z" fill="#779fff" stroke="#b0d8ff" stroke-width="2" />
        <use href="#rack" x="272" y="55" />
        <use href="#rack" x="106" y="132" transform="translate(16 15) scale(.87)" />
        <path d="M365 362l165 -83" stroke="#2b53a9" stroke-width="61" />
        <path d="M365 352l165 -83" stroke="#bde5ff" stroke-width="54" />
        <path d="M365 352l165 -83" stroke="#6597ec" stroke-width="51" stroke-dasharray="3 9" />
        <use href="#box" x="360" y="291" />
        <use href="#box" x="454" y="244" />
        <g fill="none" stroke="#9df4ff" stroke-width="2" stroke-dasharray="6 6">
          <path d="M124 104V75l105 -52 56 28M495 174l76 -38v107" />
        </g>
        <g fill="#93fcfa" stroke="#b7ffff" stroke-opacity=".25" stroke-width="10">
          <circle cx="124" cy="104" r="5" />
          <circle cx="571" cy="136" r="5" />
        </g>
      </svg>
    </section>
    <section class="signin">
      <form @submit.prevent="login">
        <h2>欢迎登录</h2>
        <p>使用你的 SmartWMS 账户进入工作台</p>
        <label
          >账号<el-input
            autocomplete="username"
            v-model="username"
            placeholder="请输入登录账号"
            :prefix-icon="UserRound"
            required
            maxlength="40"
        /></label>
        <label
          >密码<el-input
            type="password"
            autocomplete="current-password"
            v-model="password"
            placeholder="请输入密码"
            show-password
            :prefix-icon="LockKeyhole"
            required
            maxlength="72"
        /></label>
        <el-button type="primary" native-type="submit" :loading="busy"
          >登录系统 <ArrowRight :size="18"
        /></el-button>
        <div class="hint">忘记密码？请联系系统管理员重置</div>
      </form>
    </section>
  </div>
</template>
