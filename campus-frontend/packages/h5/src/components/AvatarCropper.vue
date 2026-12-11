<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'

const props = defineProps<{ file:File; saving:boolean; error:string }>()
const emit = defineEmits<{ cancel:[]; confirm:[file:File] }>()
const canvas = ref<HTMLCanvasElement>()
const frame = ref<HTMLElement>()
const ready = ref(false)
const loadError = ref('')
const zoom = ref(1)
const offset = { x:0, y:0 }
const pointers = new Map<number, {x:number; y:number}>()
const exporting = ref(false)
const busy = computed(() => props.saving || exporting.value)
let bitmap:ImageBitmap | undefined
let observer:ResizeObserver | undefined
let size = 280
let active = true
const previousOverflow = document.body.style.overflow
let gesture = { x:0, y:0, distance:0 }

function bounds() {
  if (!bitmap) return
  const scale = Math.max(size / bitmap.width, size / bitmap.height) * zoom.value
  const maxX = (bitmap.width * scale - size) / 2
  const maxY = (bitmap.height * scale - size) / 2
  offset.x = Math.max(-maxX, Math.min(maxX, offset.x))
  offset.y = Math.max(-maxY, Math.min(maxY, offset.y))
}

function draw() {
  const context = canvas.value?.getContext('2d')
  if (!context || !bitmap) return
  bounds()
  const scale = Math.max(size / bitmap.width, size / bitmap.height) * zoom.value
  context.clearRect(0, 0, 512, 512)
  context.drawImage(bitmap, (size / 2 + offset.x - bitmap.width * scale / 2) * 512 / size,
    (size / 2 + offset.y - bitmap.height * scale / 2) * 512 / size,
    bitmap.width * scale * 512 / size, bitmap.height * scale * 512 / size)
}

function currentGesture() {
  const points = [...pointers.values()]
  const first = points[0]
  const second = points[1] || first
  return {x:(first.x + second.x) / 2, y:(first.y + second.y) / 2,
    distance:Math.hypot(first.x - second.x, first.y - second.y)}
}

function pointerDown(event:PointerEvent) {
  if (!ready.value || busy.value) return
  canvas.value?.setPointerCapture(event.pointerId)
  pointers.set(event.pointerId, {x:event.clientX, y:event.clientY})
  gesture = currentGesture()
}

function pointerMove(event:PointerEvent) {
  if (!pointers.has(event.pointerId) || busy.value) return
  pointers.set(event.pointerId, {x:event.clientX, y:event.clientY})
  const next = currentGesture()
  if (gesture.distance > 0 && next.distance > 0) {
    const previousZoom = zoom.value
    zoom.value = Math.min(4, Math.max(1, zoom.value * next.distance / gesture.distance))
    const ratio = zoom.value / previousZoom
    const rect = canvas.value!.getBoundingClientRect()
    offset.x = (offset.x - (gesture.x - rect.left - size / 2)) * ratio + next.x - rect.left - size / 2
    offset.y = (offset.y - (gesture.y - rect.top - size / 2)) * ratio + next.y - rect.top - size / 2
  } else {
    offset.x += next.x - gesture.x
    offset.y += next.y - gesture.y
  }
  gesture = next
  draw()
}

function pointerUp(event:PointerEvent) {
  pointers.delete(event.pointerId)
  if (pointers.size) gesture = currentGesture()
}

async function confirm() {
  if (!ready.value || busy.value || !canvas.value) return
  exporting.value = true
  try {
    const blob = await new Promise<Blob | null>(resolve => canvas.value!.toBlob(resolve, 'image/png'))
    if (!blob) throw new Error('头像裁剪失败，请重新选择图片')
    emit('confirm', new File([blob], 'avatar.png', {type:'image/png'}))
  } catch (error:any) { loadError.value = error.message || '头像裁剪失败' }
  finally { exporting.value = false }
}

watch(zoom, draw)
onMounted(async () => {
  document.body.style.overflow = 'hidden'
  try {
    const image = await createImageBitmap(props.file, {imageOrientation:'from-image'})
    if (!active) { image.close(); return }
    bitmap = image
    ready.value = true
    await nextTick()
    observer = new ResizeObserver(() => {
      const nextSize = frame.value?.clientWidth || size
      offset.x *= nextSize / size
      offset.y *= nextSize / size
      size = nextSize
      draw()
    })
    observer.observe(frame.value!)
    draw()
  } catch { loadError.value = '图片无法读取，请选择其他图片' }
})
onUnmounted(() => { active = false; observer?.disconnect(); bitmap?.close(); document.body.style.overflow = previousOverflow })
</script>

<template>
  <Teleport to="body">
    <div class="crop-overlay" @keydown.esc="!busy && emit('cancel')">
      <section class="crop-dialog" role="dialog" aria-modal="true" aria-labelledby="avatar-crop-title">
        <header><button type="button" :disabled="busy" @click="emit('cancel')">取消</button><h2 id="avatar-crop-title">裁剪头像</h2><button type="button" :disabled="!ready || busy" @click="confirm">{{ busy ? '保存中…' : '完成' }}</button></header>
        <p id="avatar-crop-help">拖动调整位置，双指或滑动缩放</p>
        <div ref="frame" class="crop-frame">
          <canvas ref="canvas" width="512" height="512" aria-label="头像裁剪区域" aria-describedby="avatar-crop-help" @pointerdown.prevent="pointerDown" @pointermove.prevent="pointerMove" @pointerup="pointerUp" @pointercancel="pointerUp" @lostpointercapture="pointerUp" />
          <div class="crop-mask"></div>
          <span v-if="!ready && !loadError" class="crop-loading">图片加载中…</span>
        </div>
        <label class="crop-zoom">缩放<input v-model.number="zoom" aria-label="头像缩放" type="range" min="1" max="4" step="0.01" :disabled="!ready || busy" /></label>
        <p v-if="error || loadError" class="crop-error" role="alert">{{ error || loadError }}</p>
      </section>
    </div>
  </Teleport>
</template>

<style scoped>
.crop-overlay{position:fixed;inset:0;z-index:3000;display:grid;place-items:center;padding:20px;background:rgba(9,18,21,.88);color:#fff;overscroll-behavior:contain}
.crop-dialog{width:min(100%,380px);max-height:100dvh;overflow:auto;border-radius:20px;padding:18px;background:#172627;box-shadow:0 16px 60px #0006}
header{display:flex;align-items:center;justify-content:space-between;gap:12px}h2{font-size:17px}header button{border:0;background:none;color:#fff;padding:10px 0;font-size:15px}header button:last-child{color:#83dfbd;font-weight:600}button:disabled{opacity:.5}
p{text-align:center;font-size:12px;color:#bed0cf;padding:18px 0;line-height:1.6}.crop-frame{position:relative;width:100%;aspect-ratio:1;overflow:hidden;background:#0c1516}canvas{display:block;width:100%;height:100%;touch-action:none;cursor:grab}canvas:active{cursor:grabbing}
.crop-mask{position:absolute;inset:0;border-radius:50%;border:1px solid #fff9;box-shadow:0 0 0 150px #0008;pointer-events:none}.crop-loading{position:absolute;inset:0;display:grid;place-items:center;font-size:13px}.crop-zoom{display:flex;align-items:center;gap:14px;font-size:13px;padding:25px 0 12px}.crop-zoom input{flex:1;min-width:0;accent-color:#83dfbd}.crop-error{color:#ffb5ac;padding-bottom:4px}
</style>
