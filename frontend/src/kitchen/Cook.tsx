import { useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import {
  ArrowLeft,
  ArrowRight,
  Timer,
  X,
  Check,
  CookingPot,
  Clock,
  CaretRight,
} from '@phosphor-icons/react'
import { load, useDish, useKitchen, useSuggestions } from './store'
import { day, food, stockKey, type Food } from './model'
import { Photo, Notice, Back, Sheet } from './ui'
import { Levels } from './Pantry'
import type { RecipeDetail } from '../types'
import './cook.css'
import { RecipeNotes, ServingControl } from './RecipeNotes'

function beep(audio: AudioContext) {
  for (const at of [0, 0.35, 0.7]) {
    const tone = audio.createOscillator(),
      volume = audio.createGain(),
      start = audio.currentTime + at
    tone.frequency.value = 880
    volume.gain.setValueAtTime(0.3, start)
    volume.gain.exponentialRampToValueAtTime(0.001, start + 0.28)
    tone.connect(volume).connect(audio.destination)
    tone.start(start)
    tone.stop(start + 0.3)
  }
}
// Giữ màn hình sáng khi đang nấu; trình duyệt không hỗ trợ hoặc từ chối thì bỏ qua.
function useAwake() {
  useEffect(() => {
    let live = true
    let lock: WakeLockSentinel | undefined
    async function hold() {
      if (document.visibilityState !== 'visible') return
      try {
        const next = await navigator.wakeLock?.request('screen')
        if (live) lock = next
        else void next?.release()
      } catch {
        /* VD: máy đang tiết kiệm pin */
      }
    }
    void hold()
    document.addEventListener('visibilitychange', hold)
    return () => {
      live = false
      document.removeEventListener('visibilitychange', hold)
      void lock?.release()
    }
  }, [])
}

interface Progress {
  index: number
  steps: number[]
  prepared?: Record<string, boolean>
  timers: Record<string, { name: string; end: number }>
}
export function Cook() {
  const { id, date } = useParams()
  const { menu, preferences } = useKitchen()
  if (id) return <Single key={id} id={id} />
  if (menu.loading || preferences.loading) return <Notice />
  if (preferences.error)
    return <Notice message="Chưa đọc được hồ sơ dị ứng" retry={preferences.reload} />
  if (menu.error) return <Notice message="Chưa tải được công thức" retry={menu.reload} />
  return <MealSteps date={date || day()} />
}
function MealSteps({ date }: { date: string }) {
  const { book } = useKitchen()
  const safe = useSuggestions()
  if (safe.loading) return <Notice />
  if (safe.error) return <Notice message="Chưa kiểm tra được hồ sơ ăn uống" retry={safe.reload} />
  const meal = book.meals[date]
  const recipes =
    meal?.ids
      .map((i) => safe.candidates.find((r) => r.id === i))
      .filter((r): r is RecipeDetail => !!r) || []
  if (!recipes.length || meal.cooked || recipes.length !== meal.ids.length)
    return (
      <Notice message="Bữa ăn không còn khả dụng">
        <Back to="/" label="Về Hôm nay" />
      </Notice>
    )
  return <Steps key={date} dishes={recipes} date={date} />
}
function Single({ id }: { id: string }) {
  const { loading, error, value, reload } = useDish(id)
  if (loading) return <Notice />
  if (error || !value)
    return (
      <Notice message="Không thể tải công thức" retry={reload}>
        <Back />
      </Notice>
    )
  return <Steps dishes={[value]} />
}
function Steps({ dishes, date }: { dishes: RecipeDetail[]; date?: string }) {
  const { storageKey, book, stock, url, patch, adjust } = useKitchen()
  const nav = useNavigate()
  const key = storageKey + '.cook.' + (date || 'single') + '.' + dishes.map((r) => r.id).join('.')
  const [progress, save] = useState<Progress>(() =>
    load(key, { steps: dishes.map(() => 0), index: 0, timers: {} }),
  )
  const [now, tick] = useState(Date.now)
  const [back, turn] = useState(false)
  const audio = useRef<AudioContext>(null)
  const rung = useRef(new Set<number>())
  useAwake()
  const [after, set] = useState(false)
  const [changes, change] = useState<Record<string, Food>>({})
  const { steps, index, timers, prepared = {} } = progress
  const dish = dishes[index],
    num = steps[index],
    s = dish.steps[num - 1]
  const heading = useRef<HTMLHeadingElement>(null)
  const last = num === dish.steps.length
  const timerId = index + '-' + num
  const requestedServings = useLocation().state?.servings
  const [singlePeople, setSinglePeople] = useState<number>(
    Number.isInteger(requestedServings) && requestedServings >= 1 && requestedServings <= 12
      ? requestedServings
      : dishes[0].servings || 4,
  )
  const people = date ? book.meals[date].people : singlePeople
  useEffect(() => {
    localStorage.setItem(key, JSON.stringify(progress))
  }, [key, progress])
  useEffect(() => {
    if (!Object.keys(timers).length) return
    const timer = setInterval(() => tick(Date.now()), 500)
    return () => clearInterval(timer)
  }, [timers])
  useEffect(() => {
    for (const { end } of Object.values(timers)) {
      if (end > now || rung.current.has(end)) continue
      rung.current.add(end)
      if (audio.current) beep(audio.current)
      navigator.vibrate?.([300, 150, 300])
    }
  }, [now, timers])
  useEffect(() => () => void audio.current?.close(), [])
  // Khi chuyển từ một bước dài, đưa hướng dẫn mới vào vùng đọc.
  function showStep() {
    requestAnimationFrame(() => {
      heading.current?.focus({ preventScroll: true })
      window.scrollTo(0, 0)
    })
  }
  function selectDish(i: number) {
    turn(i < index)
    save({ ...progress, index: i })
    showStep()
  }
  function move(n: number) {
    showStep()
    turn(n < num)
    save({ ...progress, steps: steps.map((step, i) => (i === index ? n : step)) })
  }
  function next() {
    turn(false)
    if (!last) move(num + 1)
    else if (index < dishes.length - 1) selectDish(index + 1)
    else set(true)
  }
  function finish(skip: boolean) {
    const meals = date
      ? { ...book.meals, [date]: { ...book.meals[date], cooked: true } }
      : book.meals
    patch({
      meals,
      list: date
        ? book.list.filter((l) => l.manual || l.checked || l.days.some((d) => d !== date))
        : book.list,
    })
    if (!skip && Object.keys(changes).length) adjust(Object.values(changes))
    localStorage.removeItem(key)
    nav(url(), { replace: true })
  }
  function stop(id: string) {
    const active = { ...timers }
    delete active[id]
    save({ ...progress, timers: active })
  }
  const ingredients = new Map(
    dishes.flatMap((r) => r.ingredients.map((i) => [stockKey(i.name), i.name] as const)),
  )
  if (!dish.steps.length)
    return (
      <Notice message="Công thức chưa có bước nấu">
        <Back />
      </Notice>
    )
  return (
    <section className="cook-page">
      <aside className="cook-side">
        <div className="between">
          <Back label="Thoát chế độ nấu" />
          <span>
            Món {index + 1}/{dishes.length}
          </span>
        </div>
        <h2>
          Vào <em>bếp</em>
        </h2>
        <div className="dish-tabs" role="group" aria-label="Món đang nấu">
          {dishes.map((r, i) => {
            const info = (
              <>
                <Photo dish={r} />
                <span>
                  <span>{r.name}</span>
                  <small>
                    <Clock /> {r.cookTimeMinutes} phút
                    {steps[i] > 0 && ' · Bước ' + steps[i] + '/' + r.steps.length}
                  </small>
                </span>
              </>
            )
            return dishes.length === 1 ? (
              <div className="single-dish" key={r.id}>
                {info}
              </div>
            ) : (
              <button key={r.id} aria-pressed={i === index} onClick={() => selectDish(i)}>
                {info}
                {i === index && <CaretRight weight="bold" />}
              </button>
            )
          })}
        </div>
        <div className="timers">
          {Object.entries(timers).map(([id, t]) => {
            const seconds = Math.max(0, Math.ceil((t.end - now) / 1000))
            return (
              <div key={id} className={seconds ? '' : 'ringing'}>
                <Timer weight="duotone" />
                <span>{t.name}</span>
                {seconds ? (
                  <strong role="timer">
                    {Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0')}
                  </strong>
                ) : (
                  <strong role="alert">Hết giờ</strong>
                )}
                <button
                  className="icon"
                  aria-label={'Tắt hẹn giờ ' + t.name}
                  onClick={() => stop(id)}
                >
                  <X />
                </button>
              </div>
            )
          })}
        </div>
        {Object.keys(timers).length > 0 && <small>Chuông chỉ kêu khi trang này đang mở.</small>}
      </aside>
      <div className="paper cook-book">
        <img
          className="cook-scene"
          src={s ? '/assets/kitchen/stove.webp' : '/assets/kitchen/prep.webp'}
          alt=""
        />
        <article className={'cooking-step' + (back ? ' back' : '')} key={timerId}>
          <div className="between">
            <span>
              <CookingPot weight="duotone" />
              {dish.name}
            </span>
            <strong>{num ? 'Bước ' + num + '/' + dish.steps.length : 'Chuẩn bị'}</strong>
          </div>
          <div className="step-track" aria-hidden="true">
            {dish.steps.map((_, i) => (
              <i key={i} className={i < num ? 'passed' : ''} />
            ))}
          </div>
          <h1 ref={heading} tabIndex={-1}>
            {s ? s.title : 'Nguyên liệu'}
          </h1>
          {s ? (
            <>
              <p>{s.content}</p>
              {s.durationMinutes > 0 && (
                <button
                  className="outline"
                  disabled={!!timers[timerId] && timers[timerId].end > now}
                  onClick={() => {
                    // Trình duyệt chỉ cho phát tiếng nếu mở âm thanh ngay trong lúc chạm.
                    audio.current ??= new AudioContext()
                    void audio.current.resume()
                    tick(Date.now())
                    save({
                      ...progress,
                      timers: {
                        ...timers,
                        [timerId]: {
                          name: dish.name + ' · Bước ' + num,
                          end: Date.now() + 60000 * s.durationMinutes,
                        },
                      },
                    })
                  }}
                >
                  <Timer />
                  {timers[timerId]
                    ? timers[timerId].end <= now
                      ? 'Hẹn lại ' + s.durationMinutes + ' phút'
                      : 'Đang hẹn giờ'
                    : 'Hẹn giờ ' + s.durationMinutes + ' phút'}
                </button>
              )}
            </>
          ) : (
            <>
              {!!dish.servings && !date && <ServingControl value={singlePeople} onChange={setSinglePeople} />}
              {!!dish.servings && <p className="recipe-timing">Lượng cho {people} người. Định lượng trong từng bước theo công thức gốc {dish.servings} người; thời gian tùy số mẻ.</p>}
              <ul>
                {dish.ingredients.map((a, i) => (
                  <li key={i}>
                    <label>
                      <input
                        type="checkbox"
                        checked={!!prepared[index + '-' + i]}
                        onChange={(e) =>
                          save({
                            ...progress,
                            prepared: { ...prepared, [index + '-' + i]: e.target.checked },
                          })
                        }
                      />
                      <span>{a.name}</span>
                      {a.amount && (
                        <small>
                          {
                            +(
                              a.amount * (people && dish.servings ? people / dish.servings : 1)
                            ).toFixed(1)
                          }{' '}
                          {a.unit}
                        </small>
                      )}
                    </label>
                  </li>
                ))}
              </ul>
              {!dish.servings && <small>Lượng theo công thức gốc, chưa quy đổi khẩu phần.</small>}
              <RecipeNotes dish={dish} />
            </>
          )}
        </article>
        <div className="cook-controls">
          <button
            className="outline"
            aria-label="Bước trước"
            disabled={!num}
            onClick={() => move(num - 1)}
          >
            <ArrowLeft />
          </button>
          <button className="primary" onClick={next}>
            {last
              ? index === dishes.length - 1
                ? 'Đã nấu xong'
                : 'Món tiếp theo'
              : num
                ? 'Bước tiếp theo'
                : 'Bắt đầu nấu'}
            {last && index === dishes.length - 1 ? <Check /> : <ArrowRight />}
          </button>
        </div>
      </div>
      {after && (
        <Sheet title="Sau khi nấu" close={() => set(false)}>
          <p>Thứ nào sắp hết hoặc hết rồi?</p>
          {[...ingredients].map(([k, name]) => {
            return (
              <div className="food-row" key={k}>
                <strong>{name}</strong>
                <Levels
                  name={name}
                  level={changes[k]?.level ?? stock[k]?.level}
                  change={(level) => {
                    // Đồ đã hết mà còn dùng thì là đồ vừa mua lại, nên tính hạn mới.
                    const old = stock[k]?.level === 'out' ? undefined : stock[k]
                    change({ ...changes, [k]: { ...(old ?? food(name)), level } })
                  }}
                />
              </div>
            )
          })}
          <div className="after-controls">
            <button className="primary" onClick={() => finish(false)}>
              Xong
            </button>
            <button className="text-link" onClick={() => finish(true)}>
              Bỏ qua
            </button>
          </div>
        </Sheet>
      )}
    </section>
  )
}
