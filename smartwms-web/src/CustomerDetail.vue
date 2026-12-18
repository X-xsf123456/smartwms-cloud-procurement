<script setup lang="ts">
import { ref } from 'vue'
import { Camera, MapPin, UserRound, FolderOpen } from 'lucide-vue-next'
import { type Row, useSession } from './api'
import { display } from './schema'
import AvatarEditor from './AvatarEditor.vue'
import Portrait from './Portrait.vue'

defineProps<{ row: Row; readonly?: boolean }>()
const emit = defineEmits<{ updated: [] }>()
const edit = ref(false),
  session = useSession()
function saved() {
  edit.value = false
  emit('updated')
}
</script>
<template>
  <div class="customer-profile">
    <div class="overview">
      <Portrait :name="row.name" :image="row.avatar" :size="76" />
      <div class="summary">
        <div class="line">
          <strong>{{ row.name }}</strong><el-tag size="small" :type="row.enabled ? 'success' : 'info'">{{
            display('enabled', row.enabled)
          }}</el-tag>
        </div>
        <div class="subtitle">{{ row.kind || '客户' }} · ID {{ row.id }}</div>
      </div>
      <el-button v-if="!readonly && row.username && session.user?.role === 'SUPER_ADMIN'" @click="edit = true"
        ><Camera :size="15" />更换头像</el-button
      >
    </div>
    <section v-if="row.username">
      <h3><UserRound :size="18" />商城账号</h3>
      <dl>
        <div>
          <dt>登录账号</dt>
          <dd>{{ row.username }}</dd>
        </div>
        <div>
          <dt>手机号</dt>
          <dd :class="{ empty: !row.phone }">{{ row.phone || '未绑定' }}</dd>
        </div>
        <div class="full">
          <dt>邮箱</dt>
          <dd :class="{ empty: !row.email }">{{ row.email || '未绑定' }}</dd>
        </div>
      </dl>
    </section>
    <section v-if="row.username">
      <h3><MapPin :size="18" />默认收货地址</h3>
      <div class="shipping" v-if="row.shipping">
        <b>{{ row.shipping.recipient }}</b> {{ row.shipping.phone }}
        <p>{{ row.shipping.address }}</p>
      </div>
      <p v-else class="empty">客户尚未设置默认收货地址</p>
    </section>
    <section>
      <h3><FolderOpen :size="18" />业务档案</h3>
      <dl>
        <div class="full">
          <dt>客户编号</dt>
          <dd>{{ row.code }}</dd>
        </div>
        <div class="full" v-if="row.archive_name !== row.name">
          <dt>档案名称</dt>
          <dd>{{ row.archive_name }}</dd>
        </div>
        <div v-if="!row.username || row.contact || row.business_phone">
          <dt>联系人</dt>
          <dd>{{ row.contact || '—' }}</dd>
        </div>
        <div v-if="!row.username || row.contact || row.business_phone">
          <dt>联系电话</dt>
          <dd>{{ row.business_phone || '—' }}</dd>
        </div>
        <div v-if="!row.username || row.address" class="full">
          <dt>业务地址</dt>
          <dd>{{ row.address || '—' }}</dd>
        </div>
        <div v-if="row.remark" class="full">
          <dt>备注</dt>
          <dd>{{ row.remark }}</dd>
        </div>
        <div>
          <dt>创建时间</dt>
          <dd>{{ display('created_at', row.created_at) }}</dd>
        </div>
        <div>
          <dt>更新时间</dt>
          <dd>{{ display('updated_at', row.updated_at) }}</dd>
        </div>
      </dl>
    </section>
    <AvatarEditor
      v-if="edit"
      :customer-id="row.id"
      :name="row.name"
      :avatar="row.avatar"
      @close="edit = false"
      @saved="saved"
    />
  </div>
</template>
<style scoped>
.customer-profile {
  padding: 0 5px;
  color: #263951;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
.overview {
  display: flex;
  gap: 16px;
  align-items: center;
  padding: 22px;
  background: linear-gradient(105deg, #edf4ff, #f6f9fe);
  border-radius: 14px;
}
.overview :deep(.portrait) {
  outline: 3px solid white;
  box-shadow: 0 4px 12px #1e4e941f;
}
.summary {
  flex: 1;
  min-width: 0;
}
.line {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.line strong {
  font-size: 21px;
  line-height: 1.3;
}
.subtitle {
  color: #627799;
  margin-top: 6px;
  font-size: 13px;
}
section {
  margin-top: 24px;
}
section + section {
  border-top: 1px solid var(--line);
  padding-top: 22px;
}
h3 {
  justify-content: flex-start;
  gap: 8px;
  font-weight: 600;
  margin-bottom: 14px;
}
h3 svg {
  color: var(--el-color-primary);
}
dl {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 15px;
  margin: 0;
}
dl div {
  display: flex;
  gap: 10px;
  min-width: 0;
}
dt,
.empty {
  color: #75859e;
}
dt {
  width: 68px;
  flex: none;
}
dd {
  margin: 0;
  min-width: 0;
}
.full {
  grid-column: 1/-1;
}
.shipping {
  background: #f6f8fc;
  border-radius: 9px;
  padding: 13px 16px;
}
.shipping b {
  margin-right: 12px;
}
.shipping p {
  color: #60718b;
  margin-top: 5px;
}
@media (max-width: 640px) {
  dl {
    grid-template-columns: 1fr;
  }
  .overview {
    flex-wrap: wrap;
    padding: 16px;
  }
  .summary {
    min-width: 120px;
  }
}
</style>
