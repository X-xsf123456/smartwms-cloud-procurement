<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { AtSign, Camera, Mail, Smartphone, LockKeyhole, LogOut, Save, UserRound } from 'lucide-vue-next'
import { useRouter } from 'vue-router'
import { useShop, type Buyer } from './shop'
import VerificationCode from './VerificationCode.vue'
import AddressBook from './AddressBook.vue'
import Avatar from './Avatar.vue'
import AvatarCrop from './AvatarCrop.vue'

const shop = useShop()
const router = useRouter()
const name = ref(''),
  username = ref(''),
  phone = ref(''),
  email = ref(''),
  password = ref('')
const avatar = ref<string | null>(null),
  file = ref<File>(),
  picker = ref<HTMLInputElement>()
const saving = ref(false),
  problem = ref('')
const emailCode = ref('')
const verifyEmail = ref(false)
const login = computed(() => username.value.trim().toLowerCase())
const changingLogin = computed(() => login.value !== shop.buyer?.username)
const validLogin = computed(() => /^[a-z0-9_.-]{3,40}$/.test(login.value))
const changingPhone = computed(() => phone.value.trim() !== (shop.buyer?.phone ?? ''))
const changingEmail = computed(() => email.value.trim().toLowerCase() !== (shop.buyer?.email ?? ''))
const emailProof = computed(() => !!email.value.trim() && (changingEmail.value || verifyEmail.value))
const requiresPassword = computed(
  () => changingLogin.value || changingPhone.value || changingEmail.value || emailProof.value,
)
const dirty = computed(
  () =>
    name.value.trim() !== shop.buyer?.name ||
    requiresPassword.value ||
    avatar.value !== (shop.buyer?.avatar ?? null),
)
const valid = computed(
  () =>
    name.value.trim() &&
    validLogin.value &&
    (!emailProof.value || emailCode.value.length === 6) &&
    (!requiresPassword.value || password.value),
)

function reset() {
  verifyEmail.value = false
  emailCode.value = ''
  name.value = shop.buyer?.name || ''
  username.value = shop.buyer?.username || ''
  phone.value = shop.buyer?.phone || ''
  email.value = shop.buyer?.email || ''
  avatar.value = shop.buyer?.avatar ?? null
  password.value = ''
  problem.value = ''
}
watch(() => shop.buyer, reset, { immediate: true })
watch(
  () => shop.buyer?.avatar,
  (next, previous) => {
    if (avatar.value === (previous ?? null) && !file.value && !saving.value) avatar.value = next ?? null
  },
)
watch(requiresPassword, (changed) => {
  if (!changed) password.value = ''
})
watch(email, () => {
  emailCode.value = ''
  verifyEmail.value = false
})
watch([name, username, phone, email, password, avatar, emailCode], () => (problem.value = ''))

function choose() {
  const input = picker.value
  const image = input?.files?.[0]
  if (!image || !input) return
  input.value = ''
  if (!['image/png', 'image/jpeg', 'image/webp'].includes(image.type))
    return shop.notify('请选择 JPG、PNG 或 WebP 图片', true)
  if (image.size > 5 * 1024 * 1024) return shop.notify('图片不能超过 5 MB', true)
  file.value = image
}
function apply(value: string) {
  avatar.value = value
  file.value = undefined
}
async function save() {
  if (!valid.value || !dirty.value || saving.value) return
  saving.value = true
  const renamed = changingLogin.value
  try {
    const updated = await shop.call<Buyer>('/profile', {
      name: name.value.trim(),
      username: renamed ? login.value : undefined,
      emailCode: emailProof.value ? emailCode.value : undefined,
      phone: changingPhone.value ? phone.value.trim() : undefined,
      email: changingEmail.value || emailProof.value ? email.value.trim() : undefined,
      currentPassword: requiresPassword.value ? password.value : undefined,
      avatar: avatar.value !== shop.buyer?.avatar ? (avatar.value ?? '') : undefined,
    })
    shop.buyer = updated
    shop.notify(renamed ? '资料已保存，下次请使用新账号登录' : '个人资料已保存')
  } catch (e: any) {
    problem.value = e.response?.data?.message || '保存失败，请稍后重试'
  } finally {
    saving.value = false
  }
}
async function logout() {
  if (confirm('确认退出当前账号？')) {
    await shop.logout()
    router.replace('/')
  }
}
</script>
<template>
  <div v-if="shop.buyer" class="narrow stack">
    <div class="row">
      <h2>个人中心</h2>
      <button class="outline" :disabled="saving" @click="logout"><LogOut :size="16" />退出登录</button>
    </div>
    <section class="panel profile">
      <div class="preview">
        <div class="portrait">
          <button
            type="button"
            class="camera"
            aria-label="选择头像图片"
            :disabled="saving"
            @click="picker?.click()"
          >
            <Avatar :avatar="avatar" :name="name.trim() || shop.buyer.name" :size="98" />
            <span><Camera :size="17" /></span>
          </button>
        </div>
        <input ref="picker" hidden type="file" accept="image/jpeg,image/png,image/webp" @change="choose" />
        <div class="tools-avatar">
          <strong>{{ name.trim() || shop.buyer.name }}</strong>
          <div class="buttons">
            <button class="text" :disabled="saving" @click="picker?.click()">更换头像</button>
            <button v-if="avatar" class="muted" :disabled="saving" @click="avatar = null">移除头像</button>
          </div>
          <small>JPG、PNG、WebP · 最大 5 MB</small>
        </div>
      </div>
      <form class="stack" @submit.prevent="save">
        <h3><UserRound />账号资料</h3>
        <label>
          <span class="row"
            >显示名称 <small>{{ name.length }} / 60</small></span
          >
          <input
            v-model="name"
            aria-label="显示名称"
            placeholder="输入姓名或昵称"
            maxlength="60"
            autocomplete="nickname"
            required
            :disabled="saving"
          />
          <small v-if="!name.trim()" class="danger">请填写显示名称</small>
        </label>
        <label>
          登录账号
          <div class="field">
            <AtSign :size="17" />
            <input
              v-model="username"
              aria-label="登录账号"
              autocomplete="username"
              autocapitalize="off"
              spellcheck="false"
              maxlength="40"
              :disabled="saving"
              required
            />
          </div>
          <small :class="{ danger: !validLogin }"
            >3–40 位，可用字母、数字、点、下划线和短横线，字母不区分大小写。</small
          >
        </label>
        <div class="contact-fields">
          <div class="contact-field">
            <div class="row">
              <label for="phone">手机号</label
              ><small v-if="shop.buyer.phone && !changingPhone">用于密码登录</small>
            </div>
            <div class="field">
              <Smartphone :size="17" />
              <input
                id="phone"
                type="tel"
                aria-label="手机号"
                v-model="phone"
                autocomplete="tel"
                maxlength="32"
                :disabled="saving"
                placeholder="可绑定大陆手机号"
              />
            </div>
          </div>
          <div class="contact-field">
            <div class="row">
              <label for="email">邮箱</label
              ><template v-if="shop.buyer.email && !changingEmail">
                <small v-if="shop.buyer.emailVerified" class="verified">已验证</small>
                <button
                  v-else
                  type="button"
                  class="text"
                  :disabled="saving"
                  @click="verifyEmail = !verifyEmail"
                >
                  {{ verifyEmail ? '取消验证' : '去验证' }}
                </button>
              </template>
            </div>
            <div class="field">
              <Mail :size="17" />
              <input
                id="email"
                type="email"
                aria-label="邮箱"
                v-model="email"
                autocomplete="email"
                maxlength="254"
                :disabled="saving"
                placeholder="可绑定邮箱地址"
              />
            </div>
          </div>
          <small>手机号用于密码登录。邮箱验证后可用验证码登录和找回密码。清空并保存可解绑。</small>
        </div>
        <VerificationCode
          v-if="emailProof"
          purpose="bind"
          v-model="emailCode"
          :identifier="email"
          label="邮箱验证码"
          :disabled="saving"
        />
        <label v-if="requiresPassword">
          当前密码
          <div class="field">
            <LockKeyhole :size="17" /><input
              v-model="password"
              type="password"
              placeholder="输入当前密码以确认修改"
              aria-label="当前密码"
              maxlength="72"
              autocomplete="current-password"
              :disabled="saving"
              required
            />
          </div>
          <small v-if="changingLogin && validLogin"
            >保存后请用新账号 <b>{{ login }}</b> 登录，原密码不变。</small
          >
        </label>
        <p v-if="problem" role="alert" class="danger">{{ problem }}</p>
        <div class="actions">
          <button v-if="dirty" type="button" class="outline" @click="reset" :disabled="saving">
            取消修改
          </button>
          <button type="submit" class="primary" :disabled="!dirty || !valid || saving">
            <Save :size="16" />{{ saving ? '保存中…' : '保存修改' }}
          </button>
        </div>
      </form>
    </section>
    <AddressBook />
    <AvatarCrop v-if="file" :file="file" @close="file = undefined" @apply="apply" />
  </div>
</template>
<style scoped lang="scss">
.profile {
  display: grid;
  grid-template-columns: 30% minmax(0, 1fr);
  gap: 36px;
  padding: 26px;
}
.preview {
  min-width: 0;
  background:
    radial-gradient(circle at 98% 0%, #ffffff61 0 18%, transparent 18.4%),
    radial-gradient(circle at 15% -14%, #cdf0e790 0 32%, transparent 32.5%),
    linear-gradient(155deg, #dff5ef, #f3faf8);
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  border-radius: 14px;
  gap: 16px;
  padding: 22px 12px;
}
.portrait,
.camera {
  position: relative;
  display: flex;
  flex-shrink: 0;
}
.camera {
  border-radius: 50%;
  border: 4px solid white;
  box-shadow: 0 5px 16px #195e511c;
}
.camera span {
  width: 32px;
  height: 32px;
  display: grid;
  place-items: center;
  position: absolute;
  bottom: 0;
  right: -2px;
  background: var(--green);
  color: white;
  border: 2px solid white;
  border-radius: 50%;
}
.camera:hover span {
  background: #006257;
}
.tools-avatar {
  min-width: 0;
  max-width: 100%;
  display: grid;
  text-align: center;
  gap: 9px;
}
.tools-avatar strong {
  font-size: 19px;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.tools-avatar small {
  font-size: 12px;
  color: #617b77;
}
.buttons,
.actions {
  display: flex;
  align-items: center;
  gap: 14px;
}
.buttons {
  justify-content: center;
}
.actions {
  justify-content: flex-end;
  gap: 10px;
}
form {
  padding: 2px 6px 2px 0;
}
form label {
  min-width: 0;
}
form input:focus {
  box-shadow: 0 0 0 3px #00857710;
}
.contact-field {
  display: grid;
  gap: 7px;
  min-width: 0;
}
.contact-field .row {
  height: 22px;
}
.contact-field button,
.verified {
  color: var(--green);
  font-size: 12px;
}
.contact-fields {
  display: grid;
  grid-template-columns: minmax(0, 0.9fr) minmax(0, 1.1fr);
  gap: 7px 14px;
  small {
    grid-column: 1/-1;
  }
}
@media (max-width: 540px) {
  .contact-fields {
    grid-template-columns: minmax(0, 1fr);
    row-gap: 12px;
  }
}
.field {
  position: relative;
  min-width: 0;
}
.field svg {
  position: absolute;
  left: 13px;
  top: 50%;
  transform: translateY(-50%);
  color: #7b938f;
}
.field input:not([type='checkbox'], [type='radio']) {
  padding-left: 39px;
}
@media (max-width: 740px) {
  .profile {
    grid-template-columns: 1fr;
    padding: 16px;
    gap: 20px;
  }
  .preview {
    flex-direction: row;
    justify-content: flex-start;
    padding: 18px 14px;
  }
  .tools-avatar {
    text-align: left;
  }
  .buttons {
    justify-content: flex-start;
    gap: 10px;
    flex-wrap: wrap;
  }
  .actions button {
    flex: 1;
  }
  form {
    padding: 0;
  }
}
@media (max-width: 420px) {
  .camera :deep(.buyer-avatar) {
    --diameter: 74px !important;
  }
  .preview {
    gap: 13px;
    padding: 16px 10px;
  }
  .camera span {
    width: 28px;
    height: 28px;
  }
}
</style>
