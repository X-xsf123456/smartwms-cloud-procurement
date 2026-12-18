<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Eye,
  EyeOff,
  LockKeyhole,
  Mail,
  Smartphone,
  UserRound,
  ContactRound,
  KeyRound,
  CircleCheck,
} from 'lucide-vue-next'
import Modal from './Modal.vue'
import VerificationCode from './VerificationCode.vue'
import { isEmail, isPhone } from './identifiers'
import { useShop } from './shop'

type Mode = 'password' | 'login' | 'register' | 'reset'
const shop = useShop()
const route = useRoute()
const router = useRouter()
const mode = ref<Mode>('password')
const input = ref<HTMLInputElement>()
const identifier = ref(''),
  username = ref(''),
  phone = ref(''),
  email = ref(''),
  password = ref(''),
  confirmPassword = ref(''),
  name = ref(''),
  code = ref('')
const visible = ref(false),
  problem = ref(''),
  success = ref(false)
const needsCode = computed(
  () =>
    mode.value === 'login' || mode.value === 'reset' || (mode.value === 'register' && !!email.value.trim()),
)
const title = computed(() =>
  mode.value === 'reset' ? '找回密码' : mode.value === 'register' ? '注册客户账号' : '登录云仓优选',
)
watch(email, () => {
  code.value = ''
  success.value = false
})
function switchTo(next: Mode) {
  if (next === mode.value) return
  mode.value = next
  password.value = confirmPassword.value = problem.value = code.value = ''
  visible.value = success.value = false
  if (next === 'register') {
    username.value = ''
    phone.value = ''
    email.value = ''
  }
  if (next === 'login' || next === 'reset') email.value = ''
  nextTick(() => input.value?.focus())
}
function dismiss() {
  if (shop.busy) return
  shop.showAuth = false
  if (!shop.token && route.meta.requiresBuyer) router.replace(route.path === '/checkout' ? '/cart' : '/')
}
async function sign() {
  if (shop.busy) return
  const key = mode.value === 'password' ? identifier.value.trim() : email.value.trim()
  const action = mode.value
  problem.value = ''
  success.value = false
  if (action === 'password') {
    if (!key) {
      problem.value = '请输入账号或手机号'
      return
    }
    if (key.includes('@')) {
      problem.value = '邮箱请切换到「邮箱验证码登录」'
      return
    }
  }
  if (needsCode.value) {
    if (!isEmail(key)) {
      problem.value = '请输入有效的邮箱地址'
      return
    }
    if (!/^\d{6}$/.test(code.value)) {
      problem.value = '请输入 6 位验证码'
      return
    }
  }
  if (action === 'register') {
    const user = username.value.trim(),
      tel = phone.value.trim()
    if (!user && !tel && !key) {
      problem.value = '请至少填写账号、手机号或邮箱中的一项'
      return
    }
    if (user && isPhone(user)) {
      problem.value = '请在手机号栏填写手机号'
      return
    }
    if (user && !/^[a-zA-Z0-9_.-]{3,40}$/.test(user)) {
      problem.value = '账号可用 3–40 位字母、数字、点、短横线或下划线'
      return
    }
    if (tel && !isPhone(tel)) {
      problem.value = '请输入有效的中国大陆手机号'
      return
    }
    if (!name.value.trim()) {
      problem.value = '请填写姓名或企业名称'
      return
    }
  }
  if (
    action !== 'login' &&
    (password.value.length < 8 ||
      !password.value.trim() ||
      new TextEncoder().encode(password.value).length > 72)
  ) {
    problem.value = '密码至少 8 位，最长 72 字节，不能全为空格'
    return
  }
  try {
    if (action === 'reset') {
      if (password.value !== confirmPassword.value) {
        problem.value = '两次输入的密码不一致'
        return
      }
      await shop.execute(async () => {
        await shop.call('/reset-password', { identifier: key, code: code.value, password: password.value })
      })
      switchTo('password')
      success.value = true
      return
    }
    await shop.execute(() =>
      shop.signin(action, key, password.value, name.value.trim(), code.value, {
        username: username.value.trim() || undefined,
        phone: phone.value.trim() || undefined,
        email: email.value.trim() || undefined,
      }),
    )
    if (!shop.showAuth && shop.destination) {
      if (route.fullPath === shop.destination) router.go(0)
      else await router.push(shop.destination)
    }
  } catch (e: any) {
    problem.value = e.response?.data?.message || shop.toast || '请求失败，请稍后再试'
  }
}
</script>
<template>
  <Modal :title="title" @close="dismiss">
    <form
      class="stack auth"
      :class="{ registration: mode === 'register' }"
      @submit.prevent="sign"
      @input="problem = ''"
      novalidate
    >
      <div v-if="mode === 'password' || mode === 'login'" role="group" aria-label="登录方式" class="methods">
        <button
          type="button"
          :aria-pressed="mode === 'password'"
          :disabled="shop.busy"
          @click="switchTo('password')"
        >
          <KeyRound :size="16" />密码登录
        </button>
        <button
          type="button"
          :aria-pressed="mode === 'login'"
          :disabled="shop.busy"
          @click="switchTo('login')"
        >
          <Mail :size="16" />邮箱验证码登录
        </button>
      </div>
      <p v-else-if="mode === 'reset'" class="muted">请使用已验证的邮箱重置密码。重置后所有设备需重新登录。</p>
      <p v-else class="muted">账号、手机号、邮箱至少填一项。填写邮箱需验证。</p>
      <p v-if="success" class="success" role="status">
        <CircleCheck :size="17" />密码已重置，请使用新密码登录。
      </p>
      <label v-if="mode === 'password'"
        >账号 / 手机号
        <span class="entry"
          ><UserRound :size="18" />
          <input
            ref="input"
            v-model="identifier"
            type="text"
            autocomplete="username"
            placeholder="请输入账号或手机号"
            maxlength="40"
            aria-label="账号 / 手机号"
            spellcheck="false"
            autocapitalize="off"
            autofocus
            required
            :disabled="shop.busy"
          />
        </span>
      </label>
      <div class="reg-pair" v-if="mode === 'register'">
        <label
          >账号
          <span class="entry"
            ><UserRound :size="17" /><input
              ref="input"
              v-model="username"
              type="text"
              autocomplete="username"
              aria-label="账号"
              maxlength="40"
              placeholder="3–40 位账号"
              autocapitalize="off"
              spellcheck="false"
              :disabled="shop.busy"
          /></span>
        </label>
        <label
          >手机号
          <span class="entry"
            ><Smartphone :size="17" /><input
              v-model="phone"
              type="tel"
              autocomplete="tel"
              aria-label="手机号"
              maxlength="32"
              placeholder="大陆手机号"
              :disabled="shop.busy"
          /></span>
        </label>
      </div>
      <label v-if="mode !== 'password'"
        >邮箱
        <span class="entry"
          ><Mail :size="18" /><input
            :ref="mode === 'register' ? undefined : 'input'"
            v-model="email"
            type="email"
            aria-label="邮箱"
            maxlength="254"
            autocomplete="email"
            :placeholder="mode === 'register' ? '填写邮箱后可用验证码登录' : '请输入已验证的邮箱'"
            spellcheck="false"
            autocapitalize="off"
            :disabled="shop.busy"
        /></span>
      </label>
      <VerificationCode
        v-if="needsCode && mode !== 'password'"
        :key="mode"
        v-model="code"
        :identifier="email"
        label="邮箱验证码"
        :purpose="mode"
        :disabled="shop.busy"
        @request="problem = ''"
      />
      <label v-if="mode === 'register'"
        >姓名或企业名称
        <span class="entry"
          ><ContactRound :size="18" /><input
            v-model="name"
            placeholder="请输入姓名或企业名称"
            maxlength="60"
            autocomplete="name"
            required
        /></span>
      </label>
      <div v-if="mode !== 'login'" class="secret">
        <div class="row">
          <label for="auth-password">{{
            mode === 'register' ? '设置密码' : mode === 'reset' ? '新密码' : '密码'
          }}</label>
          <button
            v-if="mode === 'password'"
            class="forgot"
            type="button"
            :disabled="shop.busy"
            @click="switchTo('reset')"
          >
            忘记密码？
          </button>
        </div>
        <div class="entry">
          <LockKeyhole :size="18" />
          <input
            id="auth-password"
            v-model="password"
            :type="visible ? 'text' : 'password'"
            required
            minlength="8"
            maxlength="72"
            placeholder="至少 8 位"
            :autocomplete="mode === 'password' ? 'current-password' : 'new-password'"
          />
          <button type="button" :aria-label="visible ? '隐藏密码' : '显示密码'" @click="visible = !visible">
            <component :is="visible ? EyeOff : Eye" :size="18" />
          </button>
        </div>
      </div>
      <label v-if="mode === 'reset'"
        >确认新密码
        <span class="entry"
          ><LockKeyhole :size="18" /><input
            type="password"
            v-model="confirmPassword"
            maxlength="72"
            placeholder="请再次输入新密码"
            autocomplete="new-password"
            required
        /></span>
      </label>
      <p v-if="problem" role="alert" class="danger">{{ problem }}</p>
      <small v-else-if="mode === 'login'"
        >请使用已验证的邮箱。未绑定邮箱时，可用账号或手机号登录后在个人中心绑定。</small
      >
      <small v-else-if="mode === 'reset'">未绑定已验证邮箱时，请联系管理员核实身份。</small>
      <small v-else-if="mode === 'register'">{{
        username.trim()
          ? '账号支持字母、数字、点、下划线和短横线。'
          : '未填写账号时会自动生成，可在个人中心查看或修改。'
      }}</small>
      <button type="submit" class="primary" :disabled="shop.busy">
        {{
          shop.busy ? '请稍候…' : mode === 'reset' ? '重置密码' : mode === 'register' ? '注册并登录' : '登录'
        }}
      </button>
      <button
        type="button"
        class="text"
        :disabled="shop.busy"
        @click="switchTo(mode === 'register' || mode === 'reset' ? 'password' : 'register')"
      >
        {{ mode === 'reset' ? '返回登录' : mode === 'register' ? '已有账号，去登录' : '没有账号？立即注册' }}
      </button>
    </form>
  </Modal>
</template>
<style scoped lang="scss">
.auth {
  grid-template-columns: minmax(0, 1fr);
}
.registration {
  gap: 13px;
}
.reg-pair {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.reg-pair label {
  min-width: 0;
}
@media (max-width: 420px) {
  .reg-pair {
    grid-template-columns: 1fr;
  }
  .methods button {
    font-size: 13px;
  }
}
.methods {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  padding: 4px;
  background: #eff5f4;
  border-radius: 11px;
  button {
    min-height: 37px;
    color: #536c69;
    font-weight: 500;
    border-radius: 8px;
  }
  [aria-pressed='true'] {
    color: #007768;
    background: #fff;
    box-shadow: 0 1px 5px #18483d19;
    font-weight: 650;
  }
}
.forgot {
  color: var(--green);
  font-size: 13px;
  padding: 0;
}
.success {
  display: flex;
  align-items: center;
  gap: 7px;
  color: #006d61;
  background: #eaf8f4;
  padding: 10px;
  border-radius: 8px;
}
.auth small,
.auth .muted {
  line-height: 1.65;
}
.secret {
  display: grid;
  gap: 7px;
}
.entry {
  display: flex;
  align-items: center;
  position: relative;
  color: #78908c;
  > svg {
    position: absolute;
    left: 13px;
    pointer-events: none;
  }
  input:not([type='checkbox'], [type='radio']) {
    padding-left: 41px;
    color: var(--ink);
    min-height: 45px;
  }
  &:focus-within {
    color: var(--green);
  }
  input:focus {
    box-shadow: 0 0 0 3px #00857710;
  }
  button {
    position: absolute;
    right: 1px;
    width: 44px;
    height: 100%;
  }
  #auth-password {
    padding-right: 44px;
  }
}
.auth .primary {
  min-height: 44px;
}
.auth small {
  color: #5f7472;
  font-size: 12px;
}
@media (max-width: 480px) {
  .auth {
    gap: 15px;
  }
  .methods button {
    gap: 4px;
  }
  .auth.registration {
    gap: 10px;
    label,
    .reg-pair,
    .secret {
      gap: 4px;
    }
    .reg-pair {
      row-gap: 10px;
    }
    .entry input:not([type='checkbox'], [type='radio']) {
      min-height: 42px;
      padding-block: 8px;
    }
    .muted {
      font-size: 13px;
    }
  }
}
</style>
