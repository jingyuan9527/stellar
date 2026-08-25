<script setup lang="ts">
import { ref } from 'vue'
import { NButton, NCard, NForm, NFormItem, NInput, NSpace, NTag, useMessage, NResult } from 'naive-ui'
import { consumeShopCard } from '@/api/shop'
import type { ShopConsumeVo } from '@/types/api'

const message = useMessage()

const cardNo = ref('')
const exchangeNote = ref('')
const submitting = ref(false)
const result = ref<ShopConsumeVo | null>(null)
const cardError = ref('')

async function submit() {
  const no = cardNo.value.trim()
  if (!no) {
    cardError.value = '请输入卡密钥'
    return
  }
  cardError.value = ''
  submitting.value = true
  try {
    result.value = await consumeShopCard({ cardNo: no, exchangeNote: exchangeNote.value.trim() || undefined })
    message.success('兑换成功')
    cardNo.value = ''
    exchangeNote.value = ''
  } finally {
    submitting.value = false
  }
}

function reset() {
  result.value = null
}
</script>

<template>
  <div class="shop-consume page-container page-enter">
    <n-result v-if="result" status="success" :title="`兑换成功 · ${result.orderNo || ''}`" description="该卡密钥已标记为已核销">
      <template #footer>
        <n-space justify="center">
          <n-tag size="small" type="success">所得：{{ result.exchangeNote || '未填写' }}</n-tag>
        </n-space>
        <div style="height: 12px" />
        <n-space justify="center">
          <n-button @click="reset">再兑换一张</n-button>
        </n-space>
      </template>
    </n-result>

    <n-card v-else :bordered="false" class="consume-card">
      <template #header>卡密自助兑换</template>
      <n-form label-placement="top" @submit.prevent="submit">
        <n-form-item label="卡密钥" :feedback="cardError" :validation-status="cardError ? 'error' : undefined">
          <n-input
            v-model:value="cardNo"
            placeholder="输入下单后收到的卡密钥"
            clearable
            :disabled="submitting"
            @keyup.enter="submit"
          />
        </n-form-item>
        <n-form-item label="兑换所得说明（可选）">
          <n-input
            v-model:value="exchangeNote"
            type="textarea"
            :rows="3"
            placeholder="例如：已激活会员，兑换所得为 90 天黄金会员"
            :disabled="submitting"
          />
        </n-form-item>
        <n-space justify="end">
          <n-button type="primary" :loading="submitting" @click="submit">兑换</n-button>
        </n-space>
      </n-form>
    </n-card>
  </div>
</template>

<style scoped>
.page-container { padding: 24px; max-width: 620px; margin: 0 auto; }
.consume-card { margin-top: 8px; }
</style>