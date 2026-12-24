<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Input from '@/components/ui/input/Input.vue'
import Badge from '@/components/ui/badge/Badge.vue'
import { useAuthStore } from '@/store/auth'
import { submitGameScore, getGameTopScores } from '@/api/game'
import type { GameScore } from '@/types/api'
import { iconMap } from '@/utils/icons'
import LeaderboardCard from './LeaderboardCard.vue'

const authStore = useAuthStore()
const notice = ref('')
let noticeTimer: number | null = null

function showNotice(text: string) {
  notice.value = text
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = ''
    noticeTimer = null
  }, 2400)
}

// ===== 常量 =====
const TOTAL_QUESTIONS = 30
const QUESTION_INTERVAL = 3000 // 每 3 秒出一题
const TICK = 100 // 100ms 节拍驱动倒计时

// ===== 类型 =====
interface Question {
  id: number
  num1: number
  num2: number
  operator: '+' | '-'
  correctAnswer: number
  questionText: string
}
interface UserAnswer {
  questionId: number
  userAnswer: number | null
  isCorrect: boolean | null
  answeredAt: Date | null
}
interface GameResult {
  totalQuestions: number
  correctAnswers: number
  score: number
  accuracy: number
  totalTime: number // 毫秒
  questionDetails: { question: Question; userAnswer: number | null; isCorrect: boolean | null }[]
}

// ===== 状态 =====
type Phase = 'idle' | 'playing' | 'result'
const phase = ref<Phase>('idle')
const questions = ref<Question[]>([])
const userAnswers = ref<UserAnswer[]>([])
const questionCounter = ref(0)
const answerCounter = ref(0)
const canAnswerQuestionId = ref<number | null>(null)
const score = ref(0)
const gameStartTime = ref<Date | null>(null)
const gameEndTime = ref<Date | null>(null)
const countdown = ref(QUESTION_INTERVAL)
const feedback = ref<{ message: string; type: '' | 'success' | 'error' }>({ message: '', type: '' })
const result = ref<GameResult | null>(null)
const inputAnswer = ref('')

// 排行榜
const leaderboard = ref<GameScore[]>([])
const showLeaderboard = ref(false)
const playerName = ref('')
const submitting = ref(false)
const submitted = ref(false)

// 计时器内部状态
let timerId: number | null = null
let startTimeoutId: number | null = null
let lastTickTime = 0
const endFlag = ref(false)

// ===== 出题 =====
function generateQuestion(id: number): Question {
  const a = Math.floor(Math.random() * 10) + 1
  const b = Math.floor(Math.random() * 10) + 1
  const operator: '+' | '-' = Math.random() > 0.5 ? '+' : '-'
  let n1 = a, n2 = b, answer: number
  if (operator === '-') {
    // 减法保证非负：被减数不小于减数
    if (n1 < n2) { [n1, n2] = [n2, n1] }
    answer = n1 - n2
  } else {
    answer = n1 + n2
  }
  return { id, num1: n1, num2: n2, operator, correctAnswer: answer, questionText: `${n1} ${operator} ${n2} = ?` }
}

function generateQuestions(): Question[] {
  const list: Question[] = []
  for (let i = 1; i <= TOTAL_QUESTIONS; i++) {
    let q: Question, tries = 0
    // 与上一题去重（题面或答案相同则重试，最多 20 次）
    do {
      q = generateQuestion(i)
      tries++
    } while (
      tries < 20 &&
      list.length > 0 &&
      (q.questionText === list[list.length - 1].questionText ||
        q.correctAnswer === list[list.length - 1].correctAnswer)
    )
    list.push(q)
  }
  return list
}

// ===== 游戏控制 =====
function startGame() {
  questions.value = generateQuestions()
  userAnswers.value = questions.value.map(q => ({
    questionId: q.id, userAnswer: null, isCorrect: null, answeredAt: null,
  }))
  questionCounter.value = 0
  answerCounter.value = 0
  canAnswerQuestionId.value = null
  score.value = 0
  gameStartTime.value = new Date()
  gameEndTime.value = null
  feedback.value = { message: '', type: '' }
  result.value = null
  inputAnswer.value = ''
  submitted.value = false
  endFlag.value = false
  phase.value = 'playing'
  // 1 秒后出第一题并启动计时（给玩家准备时间）
  startTimeoutId = window.setTimeout(() => {
    startTimeoutId = null
    questionCounter.value = 1
    startTimer()
  }, 1000)
}

function startTimer() {
  countdown.value = QUESTION_INTERVAL
  lastTickTime = 0
  timerId = window.setInterval(() => {
    countdown.value -= TICK
    if (countdown.value <= 100) {
      const now = Date.now()
      // 100ms 节流去抖，避免重复触发
      if (now - lastTickTime < 100) {
        countdown.value = QUESTION_INTERVAL
        return
      }
      lastTickTime = now
      if (endFlag.value) {
        endFlag.value = false
        stopTimer()
        gameEndTime.value = new Date()
        computeResult()
        phase.value = 'result'
      } else {
        advance()
        countdown.value = QUESTION_INTERVAL
      }
    }
  }, TICK)
}

function stopTimer() {
  if (startTimeoutId !== null) {
    clearTimeout(startTimeoutId)
    startTimeoutId = null
  }
  if (timerId !== null) {
    clearInterval(timerId)
    timerId = null
  }
}

// 每 3 秒推进一步：出新一题 + 开放下一答题窗口
function advance() {
  let newQ = questionCounter.value
  let newA = answerCounter.value
  let newCanAnswer = canAnswerQuestionId.value
  let newAnswers = userAnswers.value

  if (questionCounter.value < TOTAL_QUESTIONS) {
    newQ = questionCounter.value + 1
  }

  // 答题解锁：第 6 题出现时开放第 1 题，之后每出一题开放下一题（滞后 5 题，考察记忆）
  const shouldOpenAnswer =
    (newQ === 6 && answerCounter.value === 0) ||
    (newQ > 6 && answerCounter.value > 0 && answerCounter.value < TOTAL_QUESTIONS)

  if (shouldOpenAnswer) {
    // 关闭上一答题窗口（未答的标记关闭时间）
    if (canAnswerQuestionId.value !== null) {
      newAnswers = userAnswers.value.map(a =>
        a.questionId === canAnswerQuestionId.value && !a.answeredAt
          ? { ...a, answeredAt: new Date() }
          : a
      )
    }
    newA = answerCounter.value + 1
    if (newA >= TOTAL_QUESTIONS) {
      // 答题窗口全开放，下一 tick 结束
      endFlag.value = true
      newA = TOTAL_QUESTIONS
      newCanAnswer = TOTAL_QUESTIONS
    } else {
      newCanAnswer = newA
    }
  }

  questionCounter.value = newQ
  answerCounter.value = newA
  canAnswerQuestionId.value = newCanAnswer
  userAnswers.value = newAnswers
  inputAnswer.value = ''
  feedback.value = { message: '', type: '' }
}

function submitAnswer() {
  const qid = canAnswerQuestionId.value
  if (!qid || !inputAnswer.value.trim()) return
  const existing = userAnswers.value.find(a => a.questionId === qid)
  if (existing && existing.userAnswer !== null) {
    feedback.value = { message: '该题已经回答过了！', type: 'error' }
    return
  }
  const ans = parseInt(inputAnswer.value, 10)
  if (isNaN(ans)) {
    feedback.value = { message: '请输入有效数字', type: 'error' }
    return
  }
  const q = questions.value.find(x => x.id === qid)
  if (!q) return
  const correct = ans === q.correctAnswer
  userAnswers.value = userAnswers.value.map(a =>
    a.questionId === qid
      ? { ...a, userAnswer: ans, isCorrect: correct, answeredAt: new Date() }
      : a
  )
  if (correct) score.value++

  // 答完最后一题且答题窗口已全开放 → 直接结束
  if (qid === TOTAL_QUESTIONS && answerCounter.value >= TOTAL_QUESTIONS) {
    stopTimer()
    gameEndTime.value = new Date()
    computeResult()
    phase.value = 'result'
    return
  }

  feedback.value = correct
    ? { message: `✅ 正确！${q.questionText.replace('?', String(ans))}`, type: 'success' }
    : { message: `❌ 错误！${q.questionText.replace('?', `${ans}，正确答案是 ${q.correctAnswer}`)}`, type: 'error' }
  inputAnswer.value = ''
}

function computeResult() {
  if (!gameEndTime.value || !gameStartTime.value) return
  const totalTime = gameEndTime.value.getTime() - gameStartTime.value.getTime()
  result.value = {
    totalQuestions: TOTAL_QUESTIONS,
    correctAnswers: score.value,
    score: score.value,
    accuracy: (score.value / TOTAL_QUESTIONS) * 100,
    totalTime,
    questionDetails: questions.value.map(q => {
      const ua = userAnswers.value.find(a => a.questionId === q.id)
      return { question: q, userAnswer: ua?.userAnswer ?? null, isCorrect: ua?.isCorrect ?? null }
    }),
  }
}

function backHome() {
  stopTimer()
  phase.value = 'idle'
  questions.value = []
  userAnswers.value = []
  questionCounter.value = 0
  answerCounter.value = 0
  canAnswerQuestionId.value = null
  score.value = 0
  gameStartTime.value = null
  gameEndTime.value = null
  result.value = null
  feedback.value = { message: '', type: '' }
  inputAnswer.value = ''
  submitted.value = false
}

// ===== 排行榜 =====
async function loadLeaderboard() {
  try {
    leaderboard.value = await getGameTopScores()
  } catch {
    // 错误已由拦截器提示
  }
}

async function submitToLeaderboard() {
  if (!playerName.value.trim() || !result.value || submitted.value) return
  submitting.value = true
  try {
    await submitGameScore({
      playerName: playerName.value.trim(),
      score: result.value.score,
      totalTime: Math.round(result.value.totalTime / 1000),
      accuracy: result.value.accuracy,
    })
    submitted.value = true
    showNotice('成绩已提交到排行榜')
    await loadLeaderboard()
    showLeaderboard.value = true
  } catch {
    // 错误已由拦截器提示
  } finally {
    submitting.value = false
  }
}

// 可答题窗口变化时自动聚焦输入框
watch(canAnswerQuestionId, async (v) => {
  if (v && phase.value === 'playing') {
    inputAnswer.value = ''
    feedback.value = { message: '', type: '' }
    await nextTick()
    document.getElementById('math-answer-input')?.focus()
  }
})

// ===== 计算属性 =====
const latestQuestion = computed(() => {
  if (questionCounter.value === 0) return null
  return questions.value.find(q => q.id === questionCounter.value) ?? null
})

// 是否显示最新题面：题全出完且答到第 26+ 题时进入纯答题阶段，不再显示
const showLatestQuestion = computed(() => {
  if (questionCounter.value === 0 || questionCounter.value > TOTAL_QUESTIONS) return false
  if (questionCounter.value === TOTAL_QUESTIONS && canAnswerQuestionId.value !== null && canAnswerQuestionId.value >= 26) {
    return false
  }
  return true
})

const questionProgress = computed(() => (questionCounter.value / TOTAL_QUESTIONS) * 100)
const answerProgress = computed(() => (answerCounter.value / TOTAL_QUESTIONS) * 100)
const countdownProgress = computed(() => (countdown.value / QUESTION_INTERVAL) * 100)

const waitHint = computed(() => {
  if (questionCounter.value === 0) return '准备中...'
  if (questionCounter.value < 6) return '第 6 题开始可以答题...'
  if (canAnswerQuestionId.value === null) return '等待下一题出现...'
  return ''
})

function formatDuration(ms: number): string {
  return Math.round(ms / 1000).toString()
}



onMounted(() => {
  // 登录用户默认填昵称
  if (authStore.userInfo?.nickname) {
    playerName.value = authStore.userInfo.nickname
  }
  loadLeaderboard()
})

onBeforeUnmount(() => {
  stopTimer()
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
})
</script>

<template>
  <div class="mx-auto flex w-full max-w-5xl flex-col gap-5 pb-8">
    <p v-if="notice" class="fixed inset-x-0 bottom-6 z-50 mx-auto w-fit rounded-md bg-foreground px-4 py-2 text-sm text-background shadow-ui" role="status">
      {{ notice }}
    </p>

    <template v-if="phase === 'idle'">
      <section class="grid gap-6 rounded-lg border border-solid border-border bg-card p-6 text-card-foreground sm:p-10 lg:grid-cols-[minmax(0,1fr)_minmax(280px,0.8fr)]">
        <div class="flex flex-col justify-center">
          <Badge variant="secondary" class="mb-5 w-fit">30 题记忆挑战</Badge>
          <h1 class="m-0 text-4xl font-semibold tracking-tight sm:text-5xl">十以内加减法</h1>
          <p class="mb-0 mt-4 max-w-xl text-base leading-7 text-muted-foreground">
            题目先出现，稍后再作答。记住你看见的数字，也记住你还欠哪一道题。
          </p>
          <div class="mt-6 flex flex-wrap gap-2">
            <Button size="lg" @click="startGame">
              <component :is="iconMap.play" class="size-4" />
              开始游戏
            </Button>
            <Button variant="outline" size="lg" @click="showLeaderboard = !showLeaderboard">
              <component :is="iconMap.trophy" class="size-4" />
              {{ showLeaderboard ? '收起排行榜' : '查看排行榜' }}
            </Button>
          </div>
        </div>

        <div class="rounded-md border border-solid border-border bg-muted/40 p-5">
          <h2 class="m-0 text-sm font-semibold">游戏规则</h2>
          <ol class="m-0 mt-4 list-inside list-decimal space-y-2.5 pl-1 text-sm leading-6 text-muted-foreground">
            <li>每 3 秒出现一道题，共 30 题。</li>
            <li>第 6 题出现后，开放第 1 题的作答。</li>
            <li>此后每出现一道新题，可作答前面的第 5 题。</li>
            <li>30 题出完后，继续回答所有未答题。</li>
          </ol>
          <p class="mb-0 mt-5 border-t border-solid border-border pt-4 text-sm leading-6 text-foreground">
            作答时不显示题目内容，考察记忆力。
          </p>
        </div>
      </section>

      <LeaderboardCard v-if="showLeaderboard" :items="leaderboard" empty-text="暂无数据，快来成为第一名！" />
    </template>

    <template v-else-if="phase === 'playing'">
      <section class="rounded-lg border border-solid border-border bg-card p-5 text-card-foreground sm:p-7" aria-live="polite">
        <div class="flex items-baseline justify-between gap-4">
          <div>
            <p class="m-0 text-xs font-medium text-muted-foreground">当前进度</p>
            <p class="m-0 mt-1 text-xl font-semibold">{{ questionCounter }} / {{ TOTAL_QUESTIONS }}</p>
          </div>
          <div class="text-right">
            <p class="m-0 text-xs font-medium text-muted-foreground">已答对</p>
            <p class="m-0 mt-1 text-2xl font-semibold text-primary">{{ score }}</p>
          </div>
        </div>

        <div class="mt-5 grid gap-4 sm:grid-cols-3">
          <div>
            <div class="flex justify-between text-xs text-muted-foreground"><span>题目进度</span><span>{{ questionCounter }}/{{ TOTAL_QUESTIONS }}</span></div>
            <div class="mt-1.5 h-1.5 overflow-hidden rounded-full bg-muted"><div class="h-full rounded-full bg-primary motion-safe:transition-[width] motion-safe:duration-300" :style="{ width: questionProgress + '%' }" /></div>
          </div>
          <div>
            <div class="flex justify-between text-xs text-muted-foreground"><span>回答进度</span><span>{{ answerCounter }}/{{ TOTAL_QUESTIONS }}</span></div>
            <div class="mt-1.5 h-1.5 overflow-hidden rounded-full bg-muted"><div class="h-full rounded-full bg-primary motion-safe:transition-[width] motion-safe:duration-300" :style="{ width: answerProgress + '%' }" /></div>
          </div>
          <div>
            <div class="flex justify-between text-xs text-muted-foreground"><span>距下一题</span><span class="tabular-nums">{{ (countdown / 1000).toFixed(1) }}s</span></div>
            <div class="mt-1.5 h-1.5 overflow-hidden rounded-full bg-muted"><div class="h-full rounded-full bg-warning motion-safe:transition-[width] motion-safe:duration-100" :style="{ width: countdownProgress + '%' }" /></div>
          </div>
        </div>

        <div class="my-8 flex min-h-36 items-center justify-center rounded-md bg-muted/50 px-4 text-center">
          <div v-if="showLatestQuestion && latestQuestion" class="text-5xl font-semibold tracking-[0.08em] sm:text-6xl">
            {{ latestQuestion.questionText }}
          </div>
          <p v-else-if="questionCounter === TOTAL_QUESTIONS" class="m-0 max-w-lg text-base leading-7 text-muted-foreground">
            题目已全部出现，请继续作答未答题目
          </p>
        </div>

        <div v-if="canAnswerQuestionId" class="rounded-md border border-solid border-border p-4 sm:p-5">
          <h2 class="m-0 text-lg font-semibold">请回答第 {{ canAnswerQuestionId }} 题</h2>
          <p class="mb-0 mt-1 text-sm text-muted-foreground">考察记忆能力，不显示题目内容</p>
          <form class="mt-4 flex flex-col gap-2 sm:flex-row" @submit.prevent="submitAnswer">
            <Input id="math-answer-input" v-model="inputAnswer" class="sm:flex-1" inputmode="numeric" placeholder="输入答案" aria-label="输入答案" />
            <Button type="submit">提交答案</Button>
          </form>
        </div>
        <p v-else-if="waitHint" class="m-0 py-2 text-center text-sm text-muted-foreground">{{ waitHint }}</p>

        <p v-if="feedback.message" class="m-0 mt-4 rounded-md px-3 py-2 text-sm" :class="feedback.type === 'success' ? 'bg-success/10 text-success' : 'bg-destructive/10 text-destructive'" role="status">
          {{ feedback.message }}
        </p>
      </section>
    </template>

    <template v-else>
      <section class="rounded-lg border border-solid border-border bg-card p-5 text-card-foreground sm:p-8">
        <h1 class="m-0 text-3xl font-semibold">本轮结束</h1>
        <div v-if="!submitted" class="mt-5 flex flex-col gap-3 rounded-md bg-muted/50 p-4 sm:flex-row sm:items-center">
          <label for="math-player-name" class="text-sm font-medium">把成绩留在排行榜上</label>
          <Input id="math-player-name" v-model="playerName" class="sm:w-48" placeholder="输入姓名" />
          <Button :disabled="!playerName.trim() || submitting" @click="submitToLeaderboard">
            {{ submitting ? '提交中…' : '提交到排行榜' }}
          </Button>
        </div>
        <Badge v-else variant="success" class="mt-5 w-fit">成绩已提交</Badge>

        <dl class="mt-6 grid gap-3 sm:grid-cols-3">
          <div class="rounded-md bg-muted/50 p-4">
            <dt class="text-xs font-medium text-muted-foreground">总得分</dt>
            <dd class="m-0 mt-1.5 text-3xl font-semibold">{{ result?.score }}/{{ TOTAL_QUESTIONS }}</dd>
          </div>
          <div class="rounded-md bg-muted/50 p-4">
            <dt class="text-xs font-medium text-muted-foreground">正确率</dt>
            <dd class="m-0 mt-1.5 text-3xl font-semibold">{{ result?.accuracy.toFixed(1) }}%</dd>
          </div>
          <div class="rounded-md bg-muted/50 p-4">
            <dt class="text-xs font-medium text-muted-foreground">用时</dt>
            <dd class="m-0 mt-1.5 text-3xl font-semibold">{{ result ? formatDuration(result.totalTime) : 0 }} 秒</dd>
          </div>
        </dl>

        <div class="mt-7">
          <h2 class="m-0 text-base font-semibold">答题详情</h2>
          <div class="mt-3 divide-y divide-solid divide-border rounded-md border border-solid border-border">
            <div v-for="d in result?.questionDetails" :key="d.question.id" class="grid grid-cols-[minmax(0,1fr)_auto_auto] items-center gap-3 px-3 py-2.5 text-sm sm:grid-cols-[minmax(0,1fr)_6rem_8rem_auto]">
              <span>第 {{ d.question.id }} 题　{{ d.question.questionText.replace('?', '') }}</span>
              <span class="text-muted-foreground">{{ d.userAnswer !== null ? d.userAnswer : '未答' }}</span>
              <span v-if="d.isCorrect === false" class="text-xs text-destructive">正确答案 {{ d.question.correctAnswer }}</span>
              <span v-else class="hidden sm:inline" />
              <span :class="d.isCorrect === true ? 'text-success' : d.isCorrect === false ? 'text-destructive' : 'text-muted-foreground'">
                {{ d.isCorrect === true ? '正确' : d.isCorrect === false ? '错误' : '—' }}
              </span>
            </div>
          </div>
        </div>

        <div class="mt-7 flex flex-wrap gap-2">
          <Button @click="startGame"><component :is="iconMap.refresh" class="size-4" />重新开始</Button>
          <Button variant="outline" @click="backHome"><component :is="iconMap.home" class="size-4" />回到首页</Button>
          <Button variant="outline" @click="showLeaderboard = !showLeaderboard">
            <component :is="iconMap.trophy" class="size-4" />{{ showLeaderboard ? '收起排行榜' : '查看排行榜' }}
          </Button>
        </div>
      </section>

      <LeaderboardCard v-if="showLeaderboard" :items="leaderboard" empty-text="暂无数据" />
    </template>
  </div>
</template>
