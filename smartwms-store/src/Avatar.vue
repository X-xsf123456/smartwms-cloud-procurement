<script setup lang="ts">
import { computed } from 'vue'
const props = defineProps<{ name: string; avatar?: string | null; size?: number }>()
const initial = computed(() => Array.from(props.name.trim())[0]?.toUpperCase() || '云')
</script>
<template>
  <div class="buyer-avatar" :style="{ '--diameter': (size || 36) + 'px' }">
    <img v-if="avatar" :src="avatar" alt="个人头像" />
    <template v-else>{{ initial }}</template>
  </div>
</template>
<style scoped>
.buyer-avatar {
  width: var(--diameter);
  height: var(--diameter);
  border-radius: 50%;
  display: grid;
  place-items: center;
  color: #007367;
  font-weight: 650;
  font-size: calc(var(--diameter) * 0.43);
  background: linear-gradient(140deg, #ddf7ef, #a4e3d4);
  line-height: 1;
  overflow: hidden;
  flex-shrink: 0;
}
img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
</style>
