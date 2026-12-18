<script setup lang="ts">
import { computed, ref, watch, onBeforeUnmount } from 'vue'
import { Camera, RotateCcw } from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import { post, confirmAction } from './api'
import Portrait from './Portrait.vue'
const props = defineProps<{ name: string; avatar?: string | null; customerId?: number }>()
const emit = defineEmits<{ close: []; saved: [] }>()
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

const picker = ref<HTMLInputElement>()
const reading = ref(false)
const saving = ref(false)
async function choose() {
  const input = picker.value
  const file = input?.files?.[0]
  if (!file || !input) return
  input.value = ''
  error.value = ''
  if (!['image/png', 'image/jpeg', 'image/webp'].includes(file.type) || file.size > 5 * 1024 * 1024) {
    error.value = '请选择不超过 5 MB 的 JPG、PNG 或 WebP 图片'
    return
  }
  reading.value = true
  try {
    const decoded = await createImageBitmap(file)
    if (disposed) {
      decoded.close()
      return
    }
    if (decoded.width * decoded.height > 40000000) {
      decoded.close()
      throw Error()
    }
    image?.close()
    image = decoded
    ready.value = true
    reset()
  } catch {
    error.value = '图片无法读取或分辨率过高，请选择另一张图片。'
  } finally {
    reading.value = false
  }
}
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

async function save(remove = false) {
  if (reading.value || saving.value || (!remove && !ready.value)) return
  const action = remove ? '移除' : '更换'
  if (
    (remove || props.customerId) &&
    !(await confirmAction(
      props.customerId
        ? '确认' + action + '客户「' + props.name + '」的头像？此操作将同步到商城个人中心。'
        : '确定移除自己的头像？',
    ))
  )
    return
  const path = props.customerId ? '/master/customer/' + props.customerId + '/avatar' : '/auth/avatar'
  const avatar = remove ? '' : canvas.value!.toDataURL('image/jpeg', 0.9)
  saving.value = true
  try {
    await post(path, { avatar })
    ElMessage.success('头像已' + (remove ? '移除' : '更新'))
    emit('saved')
  } finally {
    saving.value = false
  }
}
</script>
<template>
  <el-dialog
    :model-value="true"
    append-to-body
    :close-on-click-modal="false"
    :show-close="!saving"
    :close-on-press-escape="!saving"
    @close="emit('close')"
    :title="customerId ? '更换客户头像' : '我的头像'"
    width="min(440px,94vw)"
  >
    <div class="avatar-edit">
      <div class="person">
        <Portrait :name="name" :image="avatar" :size="44" /><strong>{{ name }}</strong>
        <el-button v-if="avatar" type="danger" link :disabled="reading || saving" @click="save(true)"
          >移除头像</el-button
        >
      </div>
      <input hidden type="file" ref="picker" accept="image/jpeg,image/png,image/webp" @change="choose" />
      <button v-if="!ready" class="pick" :disabled="reading" @click="picker?.click()">
        <Camera :size="28" />{{ reading ? '正在读取…' : '选择图片' }}<small>JPG、PNG、WebP · 最大 5 MB</small>
      </button>
      <div v-show="ready" class="stage">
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
      <template v-if="ready">
        <div class="scale">
          <el-button link type="primary" :disabled="reading || saving" @click="picker?.click()"
            >重新选择</el-button
          >
          <input aria-label="头像缩放" type="range" min="1" max="4" step=".01" v-model.number="zoom" />
          <el-button link :disabled="saving" @click="reset"><RotateCcw :size="14" />重置</el-button>
        </div>
        <small>拖动图片调整位置，滑动滑块缩放。</small>
      </template>
      <div v-if="error" role="alert">{{ error }}</div>
    </div>
    <template #footer
      ><el-button :disabled="saving" @click="emit('close')">取消</el-button
      ><el-button
        type="primary"
        :loading="saving"
        :disabled="!ready || reading || !!error"
        @click="save(false)"
        >保存头像</el-button
      ></template
    >
  </el-dialog>
</template>
<style scoped>
.avatar-edit {
  display: grid;
  gap: 16px;
  grid-template-columns: minmax(0, 1fr);
}
.person,
.scale {
  display: flex;
  align-items: center;
  gap: 12px;
}
.person strong {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.scale input {
  flex: 1;
  min-width: 0;
  accent-color: var(--el-color-primary);
}
.pick {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 10px;
  height: 190px;
  border: 1px dashed #aac2f5;
  color: #3067ef;
  background: #f4f8ff;
  border-radius: 12px;
}
.pick:hover {
  border-color: #3067ef;
}
small {
  color: #75849e;
  font-size: 13px;
  text-align: center;
}
[role='alert'] {
  color: #c74343;
}
.stage {
  display: grid;
  place-items: center;
  padding: 20px 0;
  background: #eff4fc;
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
    0 0 0 300px #1d3d7630;
}
canvas:active {
  cursor: grabbing;
}
</style>
