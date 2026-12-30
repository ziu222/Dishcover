import { useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import {
  ArrowUp,
  ArrowUpRight,
  Clock,
  Egg,
  Leaf,
  Warning,
  ArrowClockwise,
} from '@phosphor-icons/react'
import { useChat, type ChatMessage, type ChatResponse } from '../hooks/useChat'
import { useKitchen, useCatalog } from '../kitchen/store'
import { conflicts, keyOf, samples } from '../kitchen/model'
import { Photo } from '../kitchen/ui'
import type { DietaryPreference, RecipeSummary } from '../types'
import './chatbot.css'

const prompts = [
  { icon: Egg, text: 'Có trứng và cà chua, nấu gì ngon?' },
  { icon: Clock, text: 'Món nào nấu dưới 20 phút?' },
  { icon: Leaf, text: 'Gợi ý món chay dễ làm' },
]

// Preview only. Match the local recipe set without sending any messages.
function preview(text: string, prefs: DietaryPreference[]): ChatResponse {
  const query = keyOf(text)
  const minutes = query.match(/(\d+)\s*phut/)
  const dishes = samples
    .filter((r) => !conflicts(r, prefs).length)
    .filter((r) => !minutes || r.cookTimeMinutes < Number(minutes[1]))
    .filter((r) => !query.includes('chay') || r.dietaryFlags.includes('vegan'))
    .map((r) => ({
      r,
      score:
        (query.includes(keyOf(r.name)) ? 20 : 0) +
        r.ingredients.filter(
          (i) =>
            query.includes(keyOf(i.name)) ||
            (query.includes('trung') && keyOf(i.name) === 'trung ga'),
        ).length,
    }))
    .sort((a, b) => b.score - a.score || a.r.cookTimeMinutes - b.r.cookTimeMinutes)
  const first = dishes[0]?.r
  return {
    answer: first
      ? 'Bạn thử ' +
        first.name.toLowerCase() +
        ' nhé. Món này cần khoảng ' +
        first.cookTimeMinutes +
        ' phút. ' +
        first.steps[0].content
      : 'Trong các công thức mẫu chưa có món phù hợp. Bạn thử đổi nguyên liệu hoặc thời gian nấu nhé.',
    sourceRecipeIds: first ? [first.id] : [],
    fallback: false,
    dietaryWarnings: [],
  }
}

function Reply({
  message,
  recipes,
  retry,
}: {
  message: ChatMessage
  recipes: RecipeSummary[]
  retry?: () => void
}) {
  const { url } = useKitchen()
  if (message.role === 'user') return <div className="ask-message">{message.content}</div>
  return (
    <div className="chef-reply">
      {message.error && (
        <strong className="danger">
          <Warning weight="fill" />
          Chưa gửi được tin nhắn
        </strong>
      )}
      {!!message.dietaryWarnings?.length && (
        <div className="risk">
          <Warning weight="fill" />{' '}
          <span>
            Hãy kiểm tra {message.dietaryWarnings.join(', ')}. Món này có thể không hợp hồ sơ ăn
            uống của bạn.
          </span>
        </div>
      )}
      <p>{message.content}</p>
      {message.sourceRecipeIds?.map((id) => {
        const recipe = recipes.find((r) => r.id === id)
        return (
          <Link
            className="paper chat-recipe"
            key={id}
            to={url('/cong-thuc/' + encodeURIComponent(id))}
          >
            {recipe && <Photo dish={recipe} />}
            <span>
              {recipe?.name ?? 'Xem công thức'}
              {recipe && <small>{recipe.cookTimeMinutes} phút</small>}
            </span>
            <ArrowUpRight />
          </Link>
        )
      })}
      {message.fallback && (
        <small>Trợ lý AI chưa phản hồi. Đây là kết quả tìm trực tiếp trong kho công thức.</small>
      )}
      {retry && (
        <button className="text-link" onClick={retry}>
          <ArrowClockwise />
          Thử lại
        </button>
      )}
    </div>
  )
}

export function Chatbot() {
  const { demo, prefs } = useKitchen()
  const { messages, sending, send } = useChat(demo ? (text) => preview(text, prefs) : undefined)
  const { value: recipes } = useCatalog()
  const [draft, setDraft] = useState('')
  const thread = useRef<HTMLDivElement>(null)
  const input = useRef<HTMLTextAreaElement>(null)
  const active = messages.length > 0

  useEffect(() => {
    const el = thread.current
    if (el) el.scrollTop = el.scrollHeight
  }, [messages, sending])

  useEffect(() => {
    const field = input.current
    if (!field) return
    field.style.height = 'auto'
    field.style.height = field.scrollHeight + 'px'
  }, [draft, active])

  function submit(e: FormEvent) {
    e.preventDefault()
    if (!draft.trim() || sending) return
    void send(draft)
    setDraft('')
    input.current?.focus()
  }

  const composer = (
    <form className="ask-form" onSubmit={submit}>
      <textarea
        rows={1}
        ref={input}
        aria-label="Nhập câu hỏi cho trợ lý"
        value={draft}
        placeholder={active ? 'Hỏi thêm về món ăn…' : 'Bạn có nguyên liệu gì?'}
        onChange={(e) => setDraft(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) submit(e)
        }}
      />
      <button type="submit" aria-label="Gửi" disabled={!draft.trim() || sending}>
        <ArrowUp weight="bold" />
      </button>
    </form>
  )

  const demoNote = demo && (
    <small className="demo-note">Bản xem thử · Trả lời từ công thức mẫu</small>
  )
  return active ? (
    <div className="conversation">
      <div className="chat-heading">
        <img src="/assets/kitchen/chef.webp" alt="" />
        <div>
          <h1>Trợ lý bếp</h1>
          {demoNote}
        </div>
      </div>
      <div className="conversation-log" ref={thread} role="log" aria-label="Cuộc trò chuyện">
        {messages.map((message, i) => {
          const previous = messages[i - 1]
          return (
            <Reply
              message={message}
              key={message.id}
              recipes={recipes}
              retry={
                message.error && previous && i === messages.length - 1 && !sending
                  ? () => void send(previous.content)
                  : undefined
              }
            />
          )
        })}
        {sending && (
          <div className="chef-wait" role="status">
            Đang xem công thức
            <span />
            <span />
            <span />
          </div>
        )}
      </div>
      {composer}
    </div>
  ) : (
    <section className="chat-start">
      <img src="/assets/kitchen/chef.webp" alt="" className="chef-portrait" />
      <h1>
        Hôm nay mình <em>nấu gì?</em>
      </h1>
      <p>Kể mình nghe trong tủ còn gì, mình sẽ gợi ý món cho bạn.</p>
      {composer}
      <div className="prompt-list">
        {prompts.map(({ icon: Icon, text }) => (
          <button key={text} onClick={() => void send(text)}>
            <Icon weight="duotone" />
            {text}
            <ArrowUpRight />
          </button>
        ))}
      </div>
      {demoNote}
    </section>
  )
}
