<script setup lang="ts">
import { ref } from 'vue'

defineOptions({ inheritAttrs: false })
defineProps<{ modelValue: string; label: string }>()
const emit = defineEmits<{ 'update:modelValue': [value: string] }>()
const visible = ref(false)
</script>

<template>
  <div class="password-input">
    <input v-bind="$attrs" :aria-label="label" :type="visible ? 'text' : 'password'" :value="modelValue"
      @input="emit('update:modelValue', ($event.target as HTMLInputElement).value)" />
    <button type="button" class="visibility" :aria-label="(visible ? '隐藏' : '显示') + label" :aria-pressed="visible"
      @click="visible = !visible">
      <span class="eye" :class="{ hidden: !visible }" aria-hidden="true"><span /></span>
    </button>
  </div>
</template>

<style scoped>
.password-input { display:flex; align-items:center; width:100%; min-width:0; gap:8px; }
input { flex:1; min-width:0; width:100%; border:0; outline:0; padding:0; margin:0; background:transparent; color:inherit; font:inherit; line-height:inherit; }
input::placeholder { color:var(--van-field-placeholder-text-color,#b8b5b1); }
.visibility { display:grid; place-items:center; flex:none; width:36px; height:32px; border:0; border-radius:5px; background:transparent; color:#7d888c; cursor:pointer; }
.visibility:focus-visible { outline:2px solid #117e78; outline-offset:2px; }
.eye { position:relative; display:grid; place-items:center; width:20px; height:13px; border:1.6px solid currentColor; border-radius:70% 20%; transform:rotate(45deg); }
.eye>span { width:6px; height:6px; border:1.4px solid currentColor; border-radius:50%; }
.eye.hidden::after { content:''; position:absolute; height:23px; width:1.6px; background:currentColor; }
</style>
