<script setup lang="ts">
import { computed, ref } from 'vue'
import { Package } from 'lucide-vue-next'
const props = defineProps<{ item: { code: string; image?: string; name: string } }>()
const failed = ref(false)
const builtin = computed(() =>
  ['SKU-1001', 'SKU-1002', 'SKU-2001', 'SKU-2002', 'SKU-3001'].includes(props.item.code) ||
  /^SKU-[1-6]1(0[1-9]|10)$/.test(props.item.code) ||
  (props.item.code === 'SKU-2004' && props.item.name.includes('笔记本电脑'))
    ? '/items/' + props.item.code + '.svg'
    : '',
)
</script>
<template>
  <div class="photo">
    <img
      v-if="!failed && (item.image || builtin)"
      :src="item.image || builtin"
      :alt="item.name"
      :class="{ remote: item.image }"
      loading="lazy"
      referrerpolicy="no-referrer"
      @error="failed = true"
    /><Package v-else :size="62" stroke-width="1.25" />
  </div>
</template>
