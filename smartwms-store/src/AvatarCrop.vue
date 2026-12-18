<script setup lang="ts">
import { ref, onMounted, watch, computed, onBeforeUnmount } from 'vue'
import { Minus, Plus, RotateCcw } from 'lucide-vue-next'
import Modal from './Modal.vue'

const props = defineProps<{ file: File }>()
const emit = defineEmits<{ close: []; apply: [jpeg: string] }>()
const canvas = ref<HTMLCanvasElement>()
const zoom = ref(1),
  ready = ref(false),
  error = ref('')
let image: ImageBitmap | undefined
let disposed = false
let x = 0,
  y = 0
let drag: { id: number; x: number; y: number } | undefined
const side = computed(() => (ready.value && image ? Math.min(image.width, image.height) / zoom.value : 0))

onMounted(async () => {
  try {
    const decoded = await createImageBitmap(props.file)
    if (disposed) {
      decoded.close()
      return
    }
    image = decoded
    if (decoded.width * decoded.height > 40000000) throw Error()
    ready.value = true
    draw()
  } catch {
    error.value = '图片无法读取或分辨率过高，请选择另一张图片。'
  }
})
onBeforeUnmount(() => {
  disposed = true
  image?.close()
})

function draw() {
  const ctx = canvas.value?.getContext('2d')
  if (!ctx || !image || !side.value) return
  const size = side.value
  const dx = (image.width - size) / 2,
    dy = (image.height - size) / 2
  x = Math.max(-dx, Math.min(dx, x))
  y = Math.max(-dy, Math.min(dy, y))
  ctx.fillStyle = 'white'
  ctx.fillRect(0, 0, 320, 320)
  ctx.imageSmoothingQuality = 'high'
  ctx.drawImage(image, dx + x, dy + y, size, size, 0, 0, 320, 320)
}
watch(zoom, draw)
function reset() {
  zoom.value = 1
  x = 0
  y = 0
  draw()
}
function start(e: PointerEvent) {
  if (!ready.value || drag) return
  canvas.value?.setPointerCapture(e.pointerId)
  drag = { id: e.pointerId, x: e.clientX, y: e.clientY }
}
function move(e: PointerEvent) {
  if (!drag || drag.id !== e.pointerId || !canvas.value) return
  const scale = side.value / canvas.value.clientWidth
  x -= (e.clientX - drag.x) * scale
  y -= (e.clientY - drag.y) * scale
  drag.x = e.clientX
  drag.y = e.clientY
  draw()
}
function nudge(e: KeyboardEvent) {
  if (!['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'].includes(e.key)) return
  e.preventDefault()
  const step = side.value / 40
  if (e.key === 'ArrowLeft') x += step
  if (e.key === 'ArrowRight') x -= step
  if (e.key === 'ArrowUp') y += step
  if (e.key === 'ArrowDown') y -= step
  draw()
}
function apply() {
  if (ready.value && canvas.value) emit('apply', canvas.value.toDataURL('image/jpeg', 0.9))
}
</script>
<template>
  <Modal title="调整头像" @close="emit('close')">
    <div class="stack crop">
      <p v-if="error" class="danger">{{ error }}</p>
      <template v-else>
        <div class="stage">
          <canvas
            ref="canvas"
            width="320"
            height="320"
            tabindex="0"
            aria-label="拖动或用方向键移动图片"
            @pointerdown="start"
            @pointermove="move"
            @lostpointercapture="drag = undefined"
            @keydown="nudge"
          />
        </div>
        <div class="row">
          <button aria-label="缩小" :disabled="zoom <= 1" @click="zoom = Math.max(1, zoom - 0.1)">
            <Minus :size="18" />
          </button>
          <input aria-label="头像缩放" type="range" min="1" max="4" step="0.01" v-model.number="zoom" />
          <button aria-label="放大" :disabled="zoom >= 4" @click="zoom = Math.min(4, zoom + 0.1)">
            <Plus :size="18" />
          </button>
          <button class="text" @click="reset"><RotateCcw :size="15" />重置</button>
        </div>
        <p class="muted">拖动图片调整位置，滑动上方滑块缩放。</p>
      </template>
      <div class="actions">
        <button class="outline" @click="emit('close')">取消</button>
        <button class="primary" :disabled="!ready || !!error" @click="apply">使用头像</button>
      </div>
    </div>
  </Modal>
</template>
<style scoped>
.stage {
  display: grid;
  place-items: center;
  padding: 20px 0;
  background: #eef4f3;
  border-radius: 14px;
  overflow: hidden;
}
canvas {
  display: block;
  width: min(272px, 64vw);
  height: auto;
  aspect-ratio: 1;
  touch-action: none;
  cursor: grab;
  border-radius: 50%;
  box-shadow:
    0 0 0 3px white,
    0 0 0 300px #163e3930;
}
canvas:active {
  cursor: grabbing;
}
.crop input[type='range'] {
  flex: 1;
  accent-color: var(--green);
  padding: 0;
  border: 0;
  min-height: 24px;
  cursor: pointer;
}
.crop p {
  margin: 0;
  text-align: center;
}
.actions {
  display: flex;
  gap: 10px;
  justify-content: flex-end;
}
</style>
