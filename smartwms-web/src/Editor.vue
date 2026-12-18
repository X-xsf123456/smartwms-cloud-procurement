<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { post, options, confirmAction, type Row } from './api'
import { forms, objects, label, ids } from './schema'
const props = defineProps<{ kind: string; row: Row }>()
const emit = defineEmits(['close', 'saved'])
const key = props.kind,
  id = props.row.id,
  fields = forms[key].split(' '),
  loading = ref(true),
  saving = ref(false)
const data = ref<Row>({}),
  refs = ref<Record<string, Row[]>>({})
const linked = key === 'customer' && !!props.row.username
const archiveLabels: Row = { name: '档案名称', phone: '业务电话', contact: '业务联系人', address: '业务地址' }
const required = ['name', 'code', 'username', 'category_id', 'unit', 'role_id', 'price', 'cost']
if (!id) required.push('password')
const types: Record<string, string> = {
  parent_id: 'category',
  category_id: 'category',
  role_id: 'roles',
  permissions: 'permissions',
  warehouses: 'warehouse',
}
const title = computed(() => (id ? '编辑' : '新增') + objects[key])
onMounted(async () => {
  for (const k of fields) {
    const v =
      linked && k === 'name'
        ? props.row.archive_name
        : linked && k === 'phone'
          ? props.row.business_phone
          : props.row[k]
    data.value[k] = ['permissions', 'warehouses'].includes(k)
      ? ids(v)
      : k === 'enabled'
        ? (v ?? true)
        : (v ?? (['price', 'cost'].includes(k) ? 0 : null))
    if (types[k])
      refs.value[k] = (await options(types[k])).filter((x: Row) => k !== 'parent_id' || x.id !== id)
  }
  loading.value = false
})
async function save() {
  if (required.some((k) => fields.includes(k) && !String(data.value[k] ?? '').trim()))
    return ElMessage.warning('请完整填写必填项')
  if (data.value.password && data.value.password.length < 8) return ElMessage.warning('密码至少 8 位')
  if (
    !(await confirmAction(
      '确定保存' + objects[key] + (['roles', 'users'].includes(key) ? '？受影响的账户需要重新登录。' : '？'),
    ))
  )
    return
  saving.value = true
  try {
    const path = ['users', 'roles'].includes(key) ? '/' + key : '/master/' + key
    await post(path + (id ? '/' + id : ''), data.value)
    ElMessage.success('保存成功')
    emit('saved')
  } finally {
    saving.value = false
  }
}
</script>
<template>
  <el-dialog
    :model-value="true"
    :title="title"
    width="min(640px,94vw)"
    @close="emit('close')"
    :close-on-click-modal="false"
  >
    <el-alert
      v-if="linked"
      :closable="false"
      type="info"
      style="margin-bottom: 16px"
      title="编辑业务档案不会修改商城昵称、登录手机号或收货地址。"
    />
    <el-form label-position="top" class="edit-form" v-loading="loading">
      <el-form-item
        v-for="k in fields"
        :key="k"
        :required="required.includes(k)"
        :label="(linked && archiveLabels[k]) || label(key, k)"
        :class="{ wide: ['remark', 'permissions', 'warehouses', 'image'].includes(k) }"
      >
        <el-switch v-if="k === 'enabled'" v-model="data[k]" active-text="启用" />
        <el-select
          v-else-if="types[k]"
          v-model="data[k]"
          :multiple="['warehouses', 'permissions'].includes(k)"
          clearable
          filterable
        >
          <el-option
            v-for="x in refs[k]"
            :key="x.id"
            :label="x.name"
            :value="x.id"
            :disabled="k === 'permissions' && (x.id === 1 || x.id === 7 || (id === 3 && x.id !== 4))"
          />
        </el-select>
        <el-input-number
          v-else-if="['capacity', 'price', 'cost'].includes(k)"
          :precision="k === 'capacity' ? 0 : 2"
          :min="0"
          v-model="data[k]"
        />
        <el-input
          v-else-if="k === 'password'"
          type="password"
          show-password
          autocomplete="new-password"
          v-model="data[k]"
          :placeholder="id ? '留空保留原密码' : '至少 8 位'"
        />
        <el-input
          v-else
          v-model="data[k]"
          :disabled="!!id && k === 'username'"
          :type="k === 'remark' ? 'textarea' : 'text'"
          :maxlength="k === 'remark' || k === 'image' ? 500 : 100"
        />
      </el-form-item>
    </el-form>
    <template #footer
      ><el-button @click="emit('close')">取消</el-button
      ><el-button type="primary" :loading="saving" :disabled="loading" @click="save"
        >保存</el-button
      ></template
    >
  </el-dialog>
</template>
