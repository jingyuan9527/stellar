<script setup lang="ts">
import { computed, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'

const open = defineModel<boolean>('open', { default: false })

const props = withDefaults(defineProps<{
  title: string
  description: string
  confirmText?: string
  destructive?: boolean
}>(), {
  confirmText: '确认',
  destructive: false,
})

const emit = defineEmits<{ confirm: [] }>()
const busy = ref(false)

async function confirm() {
  if (busy.value) return
  busy.value = true
  try {
    emit('confirm')
    open.value = false
  } finally {
    busy.value = false
  }
}

const confirmVariant = computed(() => (props.destructive ? 'destructive' : 'default'))
</script>

<template>
  <Dialog v-model:open="open" :title="title" :description="description" class="max-w-md">
    <div class="flex justify-end gap-2 border-t border-solid border-border/70 pt-4">
      <Button variant="outline" @click="open = false">取消</Button>
      <Button :variant="confirmVariant" :disabled="busy" @click="confirm">
        {{ confirmText }}
      </Button>
    </div>
  </Dialog>
</template>
