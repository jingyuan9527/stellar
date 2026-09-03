<script setup lang="ts">
import { computed } from 'vue'
import { NButton, NImage, NSpace, NText, useMessage } from 'naive-ui'

/**
 * 商品兑换内容展示：文本(链接自动可点/可复制) + 图片。
 * 兑换成功页与我的订单页共用，核销后才由后端下发数据。
 */
const props = defineProps<{
  text?: string | null
  image?: string | null
}>()

const message = useMessage()

const hasText = computed(() => !!props.text?.trim())
const isLink = computed(() => /^https?:\/\//i.test((props.text || '').trim()))

function copyText() {
  navigator.clipboard?.writeText(props.text || '').then(() => message.success('已复制')).catch(() => message.error('复制失败'))
}
</script>

<template>
  <div v-if="hasText || image" class="product-content">
    <n-space v-if="hasText" align="center" :size="8" :wrap-item="false">
      <a v-if="isLink" :href="(text || '').trim()" target="_blank" rel="noopener" class="content-link">{{ text }}</a>
      <n-text v-else>{{ text }}</n-text>
      <n-button size="tiny" quaternary @click="copyText">复制</n-button>
    </n-space>
    <n-image
      v-if="image"
      :src="image"
      width="160"
      object-fit="contain"
      class="content-image"
      :img-props="{ alt: '商品内容' }"
    />
  </div>
</template>

<style scoped>
.product-content {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
}

.content-link {
  word-break: break-all;
}

.content-image {
  border-radius: var(--r-lg);
}
</style>
