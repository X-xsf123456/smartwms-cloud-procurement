<script setup lang="ts">
import { ref } from 'vue'
import { MapPin, Plus } from 'lucide-vue-next'
import { useShop, type Address } from './shop'
import Modal from './Modal.vue'
const shop = useShop(),
  editing = ref<Address>(),
  err = ref('')
const selected = defineModel<number>()
defineProps<{ choose?: boolean }>()
function edit(a?: Address) {
  err.value = ''
  editing.value = a ? { ...a } : { recipient: '', phone: '', address: '', preferred: !shop.addresses.length }
}
async function save() {
  const a = editing.value!
  if (!a.address.trim() || !a.recipient.trim() || a.phone.replace(/[^0-9]/g, '').length < 6) {
    err.value = '请填写完整的收货人、地址和联系电话'
    return
  }
  await shop.execute(async () => {
    try {
      const id = await shop.call<number>('/addresses', a)
      await shop.refreshAddresses()
      selected.value = id
      editing.value = undefined
      shop.notify('收货地址已保存')
    } catch {
      err.value = shop.toast
    }
  })
}
async function remove(a: Address) {
  if (!confirm('确认删除该收货地址？历史订单不受影响。')) return
  await shop.execute(async () => {
    await shop.call('/addresses/' + a.id + '/remove', {})
    await shop.refreshAddresses()
    if (selected.value === a.id) selected.value = shop.addresses[0]?.id
  })
}
</script>
<template>
  <section class="panel stack">
    <div class="row">
      <h3><MapPin />收货地址</h3>
      <button class="text" @click="edit()"><Plus :size="16" />新增地址</button>
    </div>
    <div
      v-for="a in shop.addresses"
      :key="a.id"
      class="address row"
      :class="{ chosen: choose && selected === a.id }"
    >
      <label
        ><input v-if="choose" v-model="selected" type="radio" name="address" :value="a.id" /><span
          ><b>{{ a.recipient }}　{{ a.phone }}</b> <small v-if="a.preferred" class="chip">默认</small>
          <p class="muted">{{ a.address }}</p></span
        ></label
      >
      <button class="text" @click="edit(a)">编辑</button
      ><button v-if="!choose" class="muted" @click="remove(a)">删除</button>
    </div>
    <p v-if="!shop.addresses.length" class="muted">请新增一个收货地址，方便仓库安排发货。</p>
  </section>
  <Modal v-if="editing" :title="editing.id ? '编辑收货地址' : '新增收货地址'" @close="editing = undefined">
    <form class="stack" @submit.prevent="save">
      <label
        >收货人<input v-model="editing.recipient" required maxlength="60" placeholder="收货人姓名"
      /></label>
      <label
        >联系电话<input v-model="editing.phone" required maxlength="24" placeholder="联系电话" type="tel"
      /></label>
      <label
        >详细地址<textarea
          v-model="editing.address"
          required
          maxlength="200"
          placeholder="省市区、街道和门牌号"
        />
      </label>
      <label class="check"
        ><input
          v-model="editing.preferred"
          type="checkbox"
          :disabled="shop.addresses.length < 2 && (!shop.addresses.length || !!editing.id)"
        />设为默认地址</label
      >
      <span class="danger" v-if="err">{{ err }}</span>
      <button class="primary" :disabled="shop.busy">保存地址</button>
    </form>
  </Modal>
</template>
