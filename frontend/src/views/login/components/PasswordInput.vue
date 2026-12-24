<script setup lang="ts">
import { ref } from 'vue'
import Input from '@/components/ui/input/Input.vue'

defineOptions({ inheritAttrs: false })

defineProps<{
  id: string
  autocomplete: 'current-password' | 'new-password'
  invalid?: boolean
  describedby?: string
}>()

const model = defineModel<string>({ required: true })
const visible = ref(false)
</script>

<template>
  <div class="relative">
    <Input
      :id="id"
      v-model="model"
      :type="visible ? 'text' : 'password'"
      :autocomplete="autocomplete"
      :aria-invalid="invalid || undefined"
      :aria-describedby="describedby"
      class="pr-14"
      v-bind="$attrs"
    />
    <button
      type="button"
      class="ui-focus absolute right-1 top-1/2 -translate-y-1/2 rounded-sm border border-solid border-transparent px-2 py-1 text-xs text-muted-foreground hover:bg-muted hover:text-foreground"
      :aria-label="visible ? '隐藏密码' : '显示密码'"
      :aria-pressed="visible"
      @click="visible = !visible"
    >
      {{ visible ? '隐藏' : '显示' }}
    </button>
  </div>
</template>
