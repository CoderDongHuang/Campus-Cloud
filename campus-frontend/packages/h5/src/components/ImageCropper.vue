<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'

const props = defineProps<{
  file:File
  kind:'avatar'|'cover'
  aspectRatio:number
  saving:boolean
  error:string
}>()
const emit = defineEmits<{ cancel:[]; confirm:[file:File] }>()
const canvas = ref<HTMLCanvasElement>()
const stage = ref<HTMLElement>()
const ready = ref(false)
const preview = ref(false)
const loadError = ref('')
const exporting = ref(false)
const busy = computed(() => props.saving || exporting.value)
const title = computed(() => props.kind === 'avatar' ? '裁剪头像' : '裁剪封面')
const cropWidth = ref(280)
const cropHeight = computed(() => cropWidth.value / props.aspectRatio)
const offset = { x:0, y:0 }
const pointers = new Map<number, {x:number; y:number}>()
const previousFocus = document.activeElement as HTMLElement | null
const previousOverflow = document.body.style.overflow
let bitmap:ImageBitmap | undefined
let observer:ResizeObserver | undefined
let previewTimer:ReturnType<typeof setTimeout> | undefined
let zoom = 1
let width = 390
let height = 600
let active = true
let gesture = { x:0, y:0, distance:0 }

function scale() {
  return Math.max(cropWidth.value / bitmap!.width, cropHeight.value / bitmap!.height) * zoom
}

function draw() {
  const context = canvas.value?.getContext('2d')
  if (!context || !bitmap) return
  const factor = scale()
  const maxX = (bitmap.width * factor - cropWidth.value) / 2
  const maxY = (bitmap.height * factor - cropHeight.value) / 2
  offset.x = Math.max(-maxX, Math.min(maxX, offset.x))
  offset.y = Math.max(-maxY, Math.min(maxY, offset.y))
  context.clearRect(0, 0, width, height)
  context.drawImage(bitmap, width / 2 + offset.x - bitmap.width * factor / 2,
    height / 2 + offset.y - bitmap.height * factor / 2, bitmap.width * factor, bitmap.height * factor)
}

function showAdjustment() {
  clearTimeout(previewTimer)
  preview.value = false
}

function schedulePreview() {
  clearTimeout(previewTimer)
  previewTimer = setTimeout(() => { preview.value = true }, 1500)
}

function currentGesture() {
  const points = [...pointers.values()]
  const first = points[0]
  const second = points[1] || first
  return {
    x:(first.x + second.x) / 2,
    y:(first.y + second.y) / 2,
    distance:Math.hypot(first.x - second.x, first.y - second.y),
  }
}

function changeZoom(nextZoom:number, previous:{x:number; y:number}, next = previous) {
  const previousZoom = zoom
  zoom = Math.min(6, Math.max(1, nextZoom))
  const ratio = zoom / previousZoom
  const rect = canvas.value!.getBoundingClientRect()
  offset.x = (offset.x - (previous.x - rect.left - width / 2)) * ratio + next.x - rect.left - width / 2
  offset.y = (offset.y - (previous.y - rect.top - height / 2)) * ratio + next.y - rect.top - height / 2
}

function pointerDown(event:PointerEvent) {
  if (!ready.value || busy.value) return
  showAdjustment()
  canvas.value?.setPointerCapture(event.pointerId)
  pointers.set(event.pointerId, {x:event.clientX, y:event.clientY})
  gesture = currentGesture()
}

function pointerMove(event:PointerEvent) {
  if (!pointers.has(event.pointerId) || busy.value) return
  pointers.set(event.pointerId, {x:event.clientX, y:event.clientY})
  const next = currentGesture()
  if (gesture.distance > 0 && next.distance > 0) changeZoom(zoom * next.distance / gesture.distance, gesture, next)
  else {
    offset.x += next.x - gesture.x
    offset.y += next.y - gesture.y
  }
  gesture = next
  draw()
}

function pointerUp(event:PointerEvent) {
  if (!pointers.delete(event.pointerId)) return
  if (pointers.size) gesture = currentGesture()
  else schedulePreview()
}

function wheel(event:WheelEvent) {
  if (!ready.value || busy.value) return
  showAdjustment()
  changeZoom(zoom * Math.exp(-event.deltaY * 0.002), {x:event.clientX, y:event.clientY})
  draw()
  schedulePreview()
}

function keydown(event:KeyboardEvent) {
  if (event.key === 'Escape' && !busy.value) {
    emit('cancel')
    return
  }
  if (!ready.value || busy.value || !['ArrowLeft','ArrowRight','ArrowUp','ArrowDown','+','-','='].includes(event.key)) return
  event.preventDefault()
  showAdjustment()
  if (event.key === 'ArrowLeft') offset.x -= 12
  if (event.key === 'ArrowRight') offset.x += 12
  if (event.key === 'ArrowUp') offset.y -= 12
  if (event.key === 'ArrowDown') offset.y += 12
  if (['+','-','='].includes(event.key)) zoom = Math.min(6, Math.max(1, zoom * (event.key === '-' ? 0.9 : 1.1)))
  draw()
  schedulePreview()
}

async function confirm() {
  if (!ready.value || busy.value || !bitmap) return
  exporting.value = true
  loadError.value = ''
  try {
    const output = document.createElement('canvas')
    output.width = props.kind === 'avatar' ? 512 : 1200
    output.height = Math.round(output.width / props.aspectRatio)
    const context = output.getContext('2d')
    if (!context) throw new Error('图片裁剪失败，请重新选择图片')
    const factor = scale()
    const sourceX = (bitmap.width * factor - cropWidth.value) / 2 - offset.x
    const sourceY = (bitmap.height * factor - cropHeight.value) / 2 - offset.y
    context.drawImage(bitmap, sourceX / factor, sourceY / factor, cropWidth.value / factor,
      cropHeight.value / factor, 0, 0, output.width, output.height)
    const blob = await new Promise<Blob | null>(resolve => output.toBlob(resolve, 'image/png'))
    if (!blob) throw new Error('图片裁剪失败，请重新选择图片')
    emit('confirm', new File([blob], props.kind + '.png', {type:'image/png'}))
  } catch (error:any) { loadError.value = error.message || '图片裁剪失败' }
  finally { exporting.value = false }
}

onMounted(async () => {
  document.body.style.overflow = 'hidden'
  stage.value?.focus()
  try {
    const image = await createImageBitmap(props.file, {imageOrientation:'from-image'})
    if (!active) {
      image.close()
      return
    }
    bitmap = image
    ready.value = true
    await nextTick()
    observer = new ResizeObserver(() => {
      width = stage.value!.clientWidth
      height = stage.value!.clientHeight
      const nextWidth = Math.min(width * 0.8, height * 0.85 * props.aspectRatio, 580)
      offset.x *= nextWidth / cropWidth.value
      offset.y *= nextWidth / cropWidth.value
      cropWidth.value = nextWidth
      const density = Math.min(window.devicePixelRatio || 1, 2)
      canvas.value!.width = Math.round(width * density)
      canvas.value!.height = Math.round(height * density)
      canvas.value!.getContext('2d')!.setTransform(density, 0, 0, density, 0, 0)
      draw()
    })
    observer.observe(stage.value!)
    schedulePreview()
  } catch { loadError.value = '图片无法读取，请选择其他图片' }
})

onUnmounted(() => {
  active = false
  clearTimeout(previewTimer)
  observer?.disconnect()
  bitmap?.close()
  document.body.style.overflow = previousOverflow
  previousFocus?.focus()
})
</script>

<template>
  <Teleport to="body">
    <section class="crop-page" role="dialog" aria-modal="true" aria-labelledby="image-crop-title" @keydown="keydown">
      <header><h1 id="image-crop-title">{{ title }}</h1></header>
      <div ref="stage" class="crop-stage" tabindex="0" :aria-label="title + '，拖动调整，双指或滚轮缩放，也可用方向键及加减键'">
        <canvas ref="canvas" :aria-label="kind === 'avatar' ? '头像裁剪区域' : '封面裁剪区域'"
          @pointerdown.prevent="pointerDown" @pointermove.prevent="pointerMove" @pointerup="pointerUp"
          @pointercancel="pointerUp" @lostpointercapture="pointerUp" @wheel.prevent="wheel" />
        <div class="crop-mask" :class="{round:kind === 'avatar',preview}" :style="{width:cropWidth + 'px',height:cropHeight + 'px'}"></div>
        <span v-if="!ready && !loadError" class="crop-loading" role="status">图片加载中…</span>
      </div>
      <footer>
        <p v-if="error || loadError" class="crop-error" role="alert">{{ error || loadError }}</p>
        <div class="crop-actions">
          <button type="button" :disabled="busy" @click="emit('cancel')">取消</button>
          <button class="save" type="button" :disabled="!ready || busy" @click="confirm">{{ busy ? '保存中…' : '保存' }}</button>
        </div>
      </footer>
    </section>
  </Teleport>
</template>

<style scoped>
.crop-page {
  position:fixed;
  inset:0;
  z-index:3000;
  display:flex;
  flex-direction:column;
  height:100dvh;
  background:#1e1e1e;
  color:#fff;
  overscroll-behavior:contain;
}
header {
  flex:none;
  padding:calc(22px + env(safe-area-inset-top)) 20px 18px;
  text-align:center;
}
h1 { margin:0; font-size:19px; font-weight:500; }
.crop-stage { position:relative; flex:1; min-height:0; overflow:hidden; outline:none; }
.crop-stage:focus-visible { outline:1px solid #ffffff60; outline-offset:-2px; }
canvas { display:block; width:100%; height:100%; touch-action:none; cursor:grab; }
canvas:active { cursor:grabbing; }
.crop-mask {
  position:absolute;
  left:50%;
  top:50%;
  transform:translate(-50%,-50%);
  border:1px solid #ffffff80;
  box-shadow:0 0 0 200vmax #1e1e1e88;
  pointer-events:none;
  transition:box-shadow .4s,border-color .4s;
}
.crop-mask.round { border-radius:50%; }
.crop-mask.preview { box-shadow:0 0 0 200vmax #1e1e1e; border-color:transparent; }
.crop-loading { position:absolute; inset:0; display:grid; place-items:center; font-size:13px; }
footer {
  flex:none;
  padding:20px 16px calc(24px + env(safe-area-inset-bottom));
  background:#1e1e1e;
}
.crop-actions { display:flex; gap:12px; max-width:720px; margin:auto; }
.crop-actions button {
  flex:1;
  border:0;
  border-radius:10px;
  padding:16px;
  color:#fff;
  background:#383838;
  font-size:17px;
}
.crop-actions .save { background:#fe2c55; }
.crop-actions button:disabled { opacity:.5; }
.crop-error { max-width:720px; margin:0 auto 14px; color:#ffb5ac; font-size:13px; line-height:1.6; text-align:center; }
</style>
