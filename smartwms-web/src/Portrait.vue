<script setup lang="ts">
defineProps<{ name: string; image?: string | null; size?: number }>()
</script>
<template>
  <span class="portrait" :style="{ '--size': (size || 36) + 'px' }" aria-hidden="true">
    <img v-if="image" :src="image" alt="" />
    <template v-else>{{ Array.from(name || '?')[0] }}</template>
  </span>
</template>
<style scoped>
.portrait {
  width: var(--size);
  height: var(--size);
  flex: none;
  border-radius: 50%;
  display: inline-grid;
  place-items: center;
  overflow: hidden;
  color: #285dcc;
  background: linear-gradient(135deg, #e0ecff, #edf3ff);
  font-weight: 600;
  font-size: calc(var(--size) * 0.41);
  line-height: 1;
}
img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
</style>
