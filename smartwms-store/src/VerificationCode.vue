<script setup lang="ts">
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { ShieldCheck } from 'lucide-vue-next'
import { useShop } from './shop'
import { isEmail } from './identifiers'

const props = defineProps<{
  identifier: string
  purpose: 'register' | 'bind' | 'login' | 'reset'
  label?: string
  disabled?: boolean
}>()
const emit = defineEmits<{ request: [] }>()
const code = defineModel<string>({ required: true })
const shop = useShop()
const preview = ref(''),
  problem = ref(''),
  sent = ref(false),
  sending = ref(false)
const remaining = ref(0)
let timer: number | undefined
const field = ref<HTMLInputElement>()
const target = computed(() => props.identifier.trim().toLowerCase())
const key = computed(() => props.purpose + '|' + target.value)
watch(key, () => {
  code.value = ''
  problem.value = ''
  sent.value = false
  preview.value = ''
  remaining.value = 0
  clearInterval(timer)
})
onBeforeUnmount(() => clearInterval(timer))
function countdown(seconds: number) {
  const end = Date.now() + seconds * 1000
  remaining.value = seconds
  clearInterval(timer)
  timer = window.setInterval(() => {
    remaining.value = Math.max(0, Math.ceil((end - Date.now()) / 1000))
    if (remaining.value === 0) clearInterval(timer)
  }, 1000)
}
function sanitize(event: Event) {
  const input = event.target as HTMLInputElement
  input.value = input.value.replace(/\D/g, '').slice(0, 6)
  code.value = input.value
}
async function send() {
  if (sending.value || remaining.value) return
  emit('request')
  problem.value = ''
  preview.value = ''
  sent.value = false
  if (!isEmail(props.identifier)) {
    problem.value = '请先填写有效的邮箱地址'
    return
  }
  const current = key.value
  sending.value = true
  code.value = ''
  try {
    const result = await shop.call<{ preview?: string; retryAfter: number }>(
      props.purpose === 'bind' ? '/binding-code' : '/code',
      { identifier: props.identifier.trim(), purpose: props.purpose },
    )
    if (current !== key.value) return
    sent.value = true
    preview.value = result.preview || ''
    countdown(result.retryAfter)
    field.value?.focus()
  } catch (e: any) {
    if (current === key.value) problem.value = e.response?.data?.message || '发送失败，请稍后重试'
  } finally {
    sending.value = false
  }
}
</script>
<template>
  <div class="verification">
    <label
      >{{ label || '验证码' }}
      <span class="code-box"
        ><ShieldCheck :size="18" />
        <input
          ref="field"
          :aria-label="label || '验证码'"
          type="text"
          inputmode="numeric"
          autocomplete="one-time-code"
          :value="code"
          @input="sanitize"
          pattern="[0-9]{6}"
          maxlength="6"
          placeholder="6 位验证码"
          required
          :disabled="disabled"
        />
      </span>
    </label>
    <button type="button" class="send" @click="send" :disabled="disabled || sending || remaining > 0">
      {{ sending ? '发送中…' : remaining ? remaining + 's 后重发' : sent ? '重新发送' : '获取验证码' }}
    </button>
  </div>
  <div v-if="problem || sent" class="feedback" aria-live="polite">
    <span v-if="problem" class="danger" role="alert">{{ problem }}</span>
    <span v-else-if="preview" class="preview"
      >本机演示码 <b>{{ preview }}</b> · 5 分钟有效，未实际发送</span
    >
    <span v-else-if="purpose === 'login' || purpose === 'reset'"
      >若该邮箱已绑定并验证，请查收验证码，5 分钟内有效。</span
    >
    <span v-else>验证码已发送，5 分钟内有效。</span>
  </div>
</template>
<style scoped>
.verification {
  position: relative;
  min-width: 0;
}
.code-box {
  position: relative;
  display: flex;
  align-items: center;
  color: #78908c;
}
.code-box svg {
  position: absolute;
  left: 13px;
  pointer-events: none;
}
.code-box:focus-within {
  color: var(--green);
}
.code-box input[type='text'] {
  padding: 10px 114px 10px 41px;
  min-height: 45px;
  color: var(--ink);
  letter-spacing: 3px;
}
.code-box input::placeholder {
  letter-spacing: 0;
}
.send {
  position: absolute;
  bottom: 11px;
  right: 0;
  color: var(--green);
  border-left: 1px solid #d8e7e4;
  min-width: 105px;
  padding: 0 10px;
  line-height: 23px;
  font-weight: 600;
  font-size: 13px;
}
.feedback {
  font-size: 12px;
  color: #627a76;
  line-height: 1.55;
  margin-top: -8px;
  overflow-wrap: anywhere;
}
.preview {
  color: #835813;
}
.preview b {
  letter-spacing: 1px;
}
@media (max-width: 380px) {
  .send {
    min-width: 94px;
    padding: 0 7px;
  }
  .code-box input[type='text'] {
    padding-right: 96px;
  }
}
</style>
