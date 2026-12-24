<script setup lang="ts">
import { reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Input from '@/components/ui/input/Input.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import { consumeShopCard } from '@/api/shop'
import type { ShopConsumeVo } from '@/types/api'
import ProductContent from '../components/ProductContent.vue'

const submitting = ref(false)
const result = ref<ShopConsumeVo | null>(null)
const form = reactive({ cardNo: '', exchangeNote: '' })
const cardError = ref('')
const notice = ref('')

function validate() {
  if (!form.cardNo.trim()) {
    cardError.value = '请输入卡密钥'
    return false
  }
  cardError.value = ''
  return true
}

async function submit() {
  if (!validate()) return
  submitting.value = true
  notice.value = ''
  try {
    result.value = await consumeShopCard({
      cardNo: form.cardNo.trim(),
      exchangeNote: form.exchangeNote.trim() || undefined,
    })
  } catch {
    notice.value = '兑换失败，请检查卡密钥后重试'
  } finally {
    submitting.value = false
  }
}

function reset() {
  result.value = null
  form.cardNo = ''
  form.exchangeNote = ''
  cardError.value = ''
  notice.value = ''
}
</script>

<template>
  <main class="mx-auto flex w-full max-w-2xl flex-col gap-5">
    <header class="flex flex-col gap-2 border-b border-border pb-4">
      <h1 class="m-0 text-2xl font-semibold text-foreground">卡密自助兑换</h1>
      <p class="m-0 text-sm leading-6 text-muted-foreground">输入收到的卡密钥，核销后可立即查看兑换内容。</p>
    </header>

    <Card v-if="result" class="p-6">
      <div class="flex flex-col gap-5">
        <div class="rounded-md border border-solid border-success/30 bg-success/10 p-4">
          <p class="m-0 text-base font-semibold text-foreground">兑换成功 · {{ result.orderNo || '' }}</p>
          <p class="mb-0 mt-1 text-sm text-muted-foreground">该卡密钥已标记为已核销</p>
        </div>
        <div>
          <span class="text-xs text-muted-foreground">所得</span>
          <Badge variant="success" class="ml-2">{{ result.exchangeNote || '未填写' }}</Badge>
        </div>
        <ProductContent
          v-if="result.contentText || result.contentImage"
          :text="result.contentText"
          :image="result.contentImage"
          class="rounded-md border border-solid border-border bg-muted/30 p-4"
        />
        <div class="flex justify-end border-t border-border pt-4">
          <Button variant="outline" @click="reset">再兑换一张</Button>
        </div>
      </div>
    </Card>

    <Card v-else class="p-6">
      <form class="flex flex-col gap-5" @submit.prevent="submit">
        <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
          卡密钥
          <Input
            v-model="form.cardNo"
            placeholder="输入下单后收到的卡密钥"
            :disabled="submitting"
            :aria-invalid="!!cardError"
            @blur="validate"
          />
        </label>
        <p v-if="cardError" role="alert" class="m-0 text-xs text-destructive">{{ cardError }}</p>
        <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
          兑换所得说明（可选）
          <Textarea
            v-model="form.exchangeNote"
            :rows="3"
            placeholder="例如：已激活会员，兑换所得为 90 天黄金会员"
            :disabled="submitting"
          />
        </label>
        <p v-if="notice" role="alert" class="m-0 text-sm text-destructive">{{ notice }}</p>
        <div class="flex justify-end border-t border-border pt-4">
          <Button type="submit" :disabled="submitting">{{ submitting ? '兑换中...' : '兑换' }}</Button>
        </div>
      </form>
    </Card>
  </main>
</template>
