<script setup lang="ts">
import { reactive, ref } from 'vue'
import { NButton, NCard, NForm, NFormItem, NInput, NSpace, NTag, useMessage, NResult } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { consumeShopCard } from '@/api/shop'
import type { ShopConsumeVo } from '@/types/api'
import ProductContent from '../components/ProductContent.vue'

const message = useMessage()

const submitting = ref(false)
const result = ref<ShopConsumeVo | null>(null)

const formRef = ref<FormInst | null>(null)
const form = reactive({ cardNo: '', exchangeNote: '' })
const rules: FormRules = {
  cardNo: [{ required: true, whitespace: true, message: '请输入卡密钥', trigger: 'blur' }],
}

async function submit(e?: Event) {
  e?.preventDefault()
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    result.value = await consumeShopCard({ cardNo: form.cardNo.trim(), exchangeNote: form.exchangeNote.trim() || undefined })
    message.success('兑换成功')
  } finally {
    submitting.value = false
  }
}

function reset() {
  result.value = null
  form.cardNo = ''
  form.exchangeNote = ''
}
</script>

<template>
  <div class="shop-consume">
    <n-result v-if="result" status="success" :title="`兑换成功 · ${result.orderNo || ''}`" description="该卡密钥已标记为已核销">
      <template #footer>
        <n-space justify="center">
          <n-tag size="small" type="success">所得：{{ result.exchangeNote || '未填写' }}</n-tag>
        </n-space>
        <div v-if="result.contentText || result.contentImage" class="content-gap" />
        <ProductContent
          v-if="result.contentText || result.contentImage"
          :text="result.contentText"
          :image="result.contentImage"
          class="result-content"
        />
        <div class="reset-gap" />
        <n-space justify="center">
          <n-button @click="reset">再兑换一张</n-button>
        </n-space>
      </template>
    </n-result>

    <n-card v-else :bordered="false" class="consume-card">
      <template #header>卡密自助兑换</template>
      <n-form ref="formRef" :model="form" :rules="rules" label-placement="top" @submit.prevent="submit">
        <n-form-item label="卡密钥" path="cardNo">
          <n-input
            v-model:value="form.cardNo"
            placeholder="输入下单后收到的卡密钥"
            clearable
            :disabled="submitting"
            @keyup.enter="submit"
          />
        </n-form-item>
        <n-form-item label="兑换所得说明（可选）">
          <n-input
            v-model:value="form.exchangeNote"
            type="textarea"
            :rows="3"
            placeholder="例如：已激活会员，兑换所得为 90 天黄金会员"
            :disabled="submitting"
          />
        </n-form-item>
        <n-space justify="end">
          <n-button type="primary" :loading="submitting" attr-type="submit" @click="submit">兑换</n-button>
        </n-space>
      </n-form>
    </n-card>
  </div>
</template>

<style scoped>
.shop-consume {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.consume-card { margin-top: var(--sp-2); }
.reset-gap { height: var(--sp-3); }
.content-gap { height: var(--sp-4); }
.result-content {
  max-width: 420px;
  margin: 0 auto;
  text-align: left;
}
</style>
