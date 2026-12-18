<script setup lang="ts">
import { computed, ref } from 'vue'
import { Check, Heart, Plus, Search, X } from 'lucide-vue-next'
import Photo from './Photo.vue'
import { money, useShop, type Product } from './shop'
const props = defineProps<{ included: Set<number>; pending: boolean }>()
const emit = defineEmits<{ add: [item: Product] }>()
const shop = useShop()
const keyword = ref('')
const liked = ref(false)
const choices = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  return shop.products.filter(
    (p) =>
      (!liked.value || shop.favorite(p.id)) &&
      [p.name, p.code, p.spec, p.category].join(' ').toLowerCase().includes(q),
  )
})
</script>

<template>
  <section class="panel picker" id="list-picker">
    <div class="row">
      <h3>
        添加商品 <small>{{ choices.length }} 款</small>
      </h3>
      <button class="like-filter" :aria-pressed="liked" @click="liked = !liked">
        <Heart :size="15" :fill="liked ? 'currentColor' : 'none'" />只看收藏
      </button>
    </div>
    <div class="lookup">
      <Search :size="17" />
      <input v-model="keyword" aria-label="在清单中查找商品" placeholder="输入名称、SKU 或分类" />
      <button v-if="keyword" aria-label="清空搜索" @click="keyword = ''"><X :size="17" /></button>
    </div>
    <div class="candidates">
      <button
        v-for="p in choices"
        :key="p.id"
        class="choice"
        :aria-label="(props.included.has(p.id) ? '已添加' : '添加') + p.name"
        :disabled="pending || props.included.has(p.id)"
        @click="emit('add', p)"
      >
        <Photo :item="p" />
        <span
          ><b>{{ p.name }}</b
          ><small>{{ p.code }}</small
          ><span class="unit">¥{{ money(p.price) }} / {{ p.unit }}</span
          ><small v-if="!p.available" class="danger"> 缺货</small></span
        >
        <Check v-if="included.has(p.id)" :size="17" /><Plus v-else :size="17" />
      </button>
      <p v-if="!choices.length" class="muted">
        {{ liked && !keyword ? '还没有收藏商品' : '未找到匹配的商品' }}
      </p>
    </div>
  </section>
</template>

<style scoped lang="scss">
.picker {
  align-self: start;
  padding: 20px;
  scroll-margin-top: 12px;
}
.like-filter {
  font-size: 13px;
  color: #607474;
}
.like-filter[aria-pressed='true'],
.like-filter:hover {
  color: var(--green);
}
.lookup {
  position: relative;
  margin: 16px 0 8px;
  display: flex;
  align-items: center;
  color: #6a8383;
}
.lookup svg,
.lookup button {
  position: absolute;
  left: 12px;
}
.lookup button {
  right: 0;
  left: auto;
  width: 38px;
  height: 100%;
}
.lookup button svg {
  position: static;
}
.lookup input:not([type='checkbox'], [type='radio']) {
  padding: 10px 35px;
  background: var(--bg);
  border-color: var(--border);
  color: var(--ink);
  font-size: 13px;
}
.candidates {
  max-height: clamp(345px, 54vh, 640px);
  overflow-y: auto;
  scrollbar-width: thin;
  scrollbar-color: #cedfdb transparent;
}
.candidates p {
  padding: 36px 0;
  text-align: center;
}
.choice {
  display: grid;
  grid-template-columns: 54px minmax(0, 1fr) 26px;
  text-align: left;
  gap: 11px;
  width: 100%;
  padding: 12px 5px 12px 0;
  border-bottom: 1px solid #edf2f1;
}
.choice:hover:not(:disabled) {
  background: #f8fbfa;
}
.choice:disabled {
  opacity: 0.62;
}
.choice b,
.choice small:first-of-type {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.choice small {
  font-size: 11px;
}
.choice b {
  font-weight: 550;
}
.choice .unit {
  font-size: 13px;
  color: var(--green);
  font-weight: 550;
}
.choice .photo {
  height: 54px;
  border-radius: 9px;
}
.choice :deep(.photo svg) {
  width: 32px;
  height: 32px;
}
.choice > svg {
  background: var(--mint);
  border-radius: 50%;
  width: 26px;
  height: 26px;
  padding: 5px;
  color: var(--green);
}
.choice:disabled > svg {
  background: transparent;
}
@media (min-width: 901px) {
  .picker {
    position: sticky;
    top: 14px;
  }
}
@media (max-width: 900px) {
  .picker {
    padding: 16px;
  }
  .candidates {
    max-height: 315px;
  }
}
</style>
