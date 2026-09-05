import { computed, ref } from 'vue'
import type { AiModel } from '@/types/api'
import { getAiModelsByType } from '@/api/ai'

export type AiSelectableModelType = 'TEXT' | 'IMAGE' | 'VIDEO'

/**
 * AI 生成器模型下拉三件套收敛（文案/图片/视频共用）：
 * models 列表 + options（带供应商标注）+ 自动选中默认模型。
 * loadModels 可传 disposed 回调（页面 onBeforeUnmount 置位的标志），卸载后不再写状态。
 */
export function useAiModelSelect(modelType: AiSelectableModelType, opts?: { autoSelect?: boolean }) {
  const models = ref<AiModel[]>([])
  const modelId = ref<number | null>(null)
  const autoSelect = opts?.autoSelect ?? true

  const modelOptions = computed(() =>
    models.value.map((m) => ({
      value: m.id,
      label: m.providerName ? `${m.model} (${m.providerName})` : m.model,
    })),
  )

  async function loadModels(disposed?: () => boolean) {
    try {
      const result = await getAiModelsByType(modelType)
      if (disposed?.()) return
      models.value = result
      if (autoSelect && modelId.value === null && models.value.length > 0) {
        const def = models.value.find((m) => m.isDefault === 1)
        modelId.value = def?.id ?? models.value[0].id
      }
    } catch {
      // 错误已由拦截器提示
    }
  }

  return { models, modelId, modelOptions, loadModels }
}
