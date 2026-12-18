<script setup lang="ts">
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { ref, computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { PanelLeft, ChevronRight, Layers3, LogOut, RefreshCw } from 'lucide-vue-next'
import { pages } from './pages'
import AvatarEditor from './AvatarEditor.vue'
import Portrait from './Portrait.vue'
import { get, post, useSession, confirmAction } from './api'
const route = useRoute(),
  router = useRouter(),
  s = useSession()
const compact = ref(innerWidth < 1100),
  reload = ref(0)
const avatar = ref<string | null>(null)
const editAvatar = ref(false)
async function refreshAvatar() {
  const id = s.user?.id
  if (!id) return
  const photo = await get('/auth/avatar')
  if (s.user?.id === id) avatar.value = photo
}
watch(
  () => s.user?.id,
  () => {
    avatar.value = null
    editAvatar.value = false
    refreshAvatar()
  },
  { immediate: true },
)
async function savedAvatar() {
  editAvatar.value = false
  await refreshAvatar()
  if (route.meta.key === 'users') reload.value++
}
const menu = computed(() => pages.filter((p) => s.can(p.permission)))
async function logout() {
  if (!(await confirmAction('确定退出当前账户？'))) return
  await post('/auth/logout')
  s.clear()
  router.replace('/login')
}
</script>
<template>
  <el-config-provider :locale="zhCn">
    <router-view v-if="route.path === '/login'" />
    <div v-else-if="s.user" class="shell" :class="{ compact }">
      <aside>
        <div class="brand"><Layers3 :size="29" /> <span>SmartWMS</span></div>
        <nav>
          <template v-for="(p, i) in menu" :key="p.key">
            <small v-if="menu[i - 1]?.group !== p.group">{{ p.group }}</small>
            <router-link :to="p.path" :title="p.title"
              ><component :is="p.icon" :size="18" /><span>{{ p.title }}</span></router-link
            >
          </template>
        </nav>
      </aside>
      <section class="workspace">
        <header>
          <button title="折叠菜单" @click="compact = !compact"><PanelLeft :size="19" /></button>
          {{ route.meta.group }} <ChevronRight :size="15" /> <strong>{{ route.meta.title }}</strong>
          <i class="push" /><button title="刷新数据" @click="reload++"><RefreshCw :size="17" /></button>
          <button
            type="button"
            class="avatar-trigger"
            title="更换我的头像"
            aria-label="更换我的头像"
            @click="editAvatar = true"
          >
            <Portrait :name="s.user.name" :image="avatar" /><b>{{ s.user.name }}</b>
          </button>
          <AvatarEditor
            v-if="editAvatar"
            :name="s.user.name"
            :avatar="avatar"
            @close="editAvatar = false"
            @saved="savedAvatar"
          />
          <button title="退出登录" @click="logout"><LogOut :size="18" /></button>
        </header>
        <main><router-view :key="route.fullPath + reload" /></main>
      </section>
    </div>
  </el-config-provider>
</template>
