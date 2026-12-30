import { useEffect, useState, type FormEvent } from 'react'
import {
  ArrowRight,
  Bird,
  BowlFood,
  Bread,
  Camera,
  Carrot,
  Clock,
  Cow,
  Drop,
  Egg,
  Fish,
  Grains,
  Leaf,
  OrangeSlice,
  PencilSimple,
  Pepper,
  Plant,
  Plus,
  Shrimp,
  type Icon,
} from '@phosphor-icons/react'
import { Link } from 'react-router-dom'
import { AnimatePresence, motion } from 'framer-motion'
import { useImageRecognition } from '../hooks/useImageRecognition'
import { food, keyOf, day, soon, expired, lookup, type Food, type Level } from './model'
import { useKitchen } from './store'
import { Notice, Sheet } from './ui'
import './pantry.css'

const categoryIcons: Record<string, Icon> = {
  rau_cu: Carrot,
  la_thom: Leaf,
  nam: Plant,
  thit: Cow,
  hai_san: Fish,
  trung_sua: Egg,
  trai_cay: OrangeSlice,
  tinh_bot: Bread,
  dau_hat: Grains,
  gia_vi: Drop,
}
function iconOf(name: string): Icon {
  const entry = lookup(name),
    key = entry?.normalizedName ?? keyOf(name)
  if (/^(rau|cai|xa lach|gia do)( |$)/.test(key)) return Leaf
  if (/^(toi|gung|sa|nghe|rieng|hanh tim|hanh tay)$/.test(key)) return Plant
  if (/^(ot|tieu|bot ot)( |$)/.test(key)) return Pepper
  if (/^tom( |$)/.test(key)) return Shrimp
  if (/( ga| vit)( |$)/.test(key) && entry?.category === 'thit') return Bird
  return categoryIcons[entry?.category ?? ''] ?? BowlFood
}
function expiryLabel(f: Food) {
  if (expired(f)) return 'Đã quá hạn'
  if (f.expiry === day()) return 'Hạn hôm nay'
  const days = Math.round((Date.parse(f.expiry) - Date.parse(day())) / 86400000)
  if (days === 1) return 'Hạn mai'
  return days > 60 ? 'Còn ' + Math.round(days / 30) + ' tháng' : 'Còn ' + days + ' ngày'
}
export function Levels({
  name,
  level,
  change,
}: {
  name: string
  level?: Level
  change: (v: Level) => void
}) {
  return (
    <div className="levels" data-active={level} role="group" aria-label={name}>
      {(['plenty', 'low', 'out'] as const).map((l, i) => (
        <button key={l} data-level={l} aria-pressed={l === level} onClick={() => change(l)}>
          {['Còn nhiều', 'Sắp hết', 'Hết'][i]}
        </button>
      ))}
    </div>
  )
}
export function Pantry() {
  const { stock, pantry, adjust, book, patch, url } = useKitchen()
  const [open, set] = useState<Food | true | null>(null)
  const [undo, remember] = useState<Food | null>(null)
  useEffect(() => {
    if (!undo) return
    const timer = setTimeout(() => remember(null), 8000)
    return () => clearTimeout(timer)
  }, [undo])
  if (pantry.loading) return <Notice />
  if (pantry.error) return <Notice message="Không đọc được tủ lạnh" retry={pantry.reload} />
  const foods = Object.values(stock)
    .filter((f) => f.level !== 'out')
    .sort((a, b) => (a.expiry || 'z').localeCompare(b.expiry || 'z'))
  const urgent = foods.filter(soon)
  const rest = foods.filter((f) => !soon(f))
  const low = foods.filter((f) => f.level === 'low').length
  function update(f: Food, level: Level) {
    adjust([{ ...f, level }])
    remember(level === 'out' ? f : null)
  }
  function shop(f: Food) {
    const list = book.list.filter((l) => keyOf(l.name) !== keyOf(f.name))
    patch({ list: [...list, { name: f.name, days: [], sources: [], manual: true, review: false }] })
    remember(null)
  }
  return (
    <div className="pantry">
      <section className="pantry-head">
        <img src="/assets/kitchen/fridge.webp" alt="" />
        <div>
          <h1>Tủ lạnh</h1>
          <p aria-live="polite">
            {foods.length ? (
              <>
                {foods.length} nguyên liệu{low > 0 && <span>{low} sắp hết</span>}
              </>
            ) : (
              'Tủ lạnh đang trống'
            )}
          </p>
          <div className="pantry-actions">
            <button aria-label="Thêm nguyên liệu" className="primary add" onClick={() => set(true)}>
              <Plus weight="bold" />
              <span>Thêm đồ</span>
            </button>
            <Link className="text-link" to={url()}>
              Xem bữa tối <ArrowRight />
            </Link>
          </div>
        </div>
      </section>
      <div className={urgent.length && rest.length ? 'shelves' : 'shelves one-group'}>
        {!foods.length ? (
          <div className="notice">
            <h2>Nhà mình có gì trong tủ?</h2>
            <p>Chọn “Thêm đồ” để nhập tên hoặc chụp ảnh nguyên liệu.</p>
          </div>
        ) : (
          [urgent, rest].map(
            (rows, i) =>
              rows.length > 0 && (
                <section key={i} className={i ? 'group-block' : 'group-block urgent'}>
                  <h2>
                    {i ? <Leaf /> : <Clock />}
                    {i ? 'Còn lại' : 'Dùng sớm'} <small>{rows.length}</small>
                  </h2>
                  <div className="paper">
                    <AnimatePresence initial={false}>
                      {rows.map((f) => {
                        const Icon = iconOf(f.name)
                        return (
                          <motion.div
                            key={f.name}
                            className="food-item"
                            initial={{ height: 0, opacity: 0 }}
                            animate={{ height: 'auto', opacity: 1 }}
                            exit={{ height: 0, opacity: 0 }}
                            transition={{ duration: 0.24, ease: [0.2, 0.8, 0.3, 1] }}
                          >
                            <div className="food-row">
                              <div className="food-name" data-category={lookup(f.name)?.category}>
                                <Icon weight="duotone" />
                                <div>
                                  <strong>{f.name}</strong>
                                  {f.expiry && (
                                    <small
                                      className={expired(f) ? 'danger' : soon(f) ? 'need' : ''}
                                      title={f.expiry.split('-').reverse().join('/')}
                                    >
                                      {expiryLabel(f)}
                                    </small>
                                  )}
                                </div>
                              </div>
                              {expired(f) ? (
                                <button className="text-link" onClick={() => set(f)}>
                                  Còn dùng được?
                                </button>
                              ) : (
                                <Levels
                                  name={f.name}
                                  level={f.level}
                                  change={(v) => update(f, v)}
                                />
                              )}
                            </div>
                          </motion.div>
                        )
                      })}
                    </AnimatePresence>
                  </div>
                </section>
              ),
          )
        )}
        {undo && (
          <div className="toast" role="status">
            <span>Đã hết {undo.name.toLowerCase()}</span>
            <button
              onClick={() => {
                adjust([undo])
                remember(null)
              }}
            >
              Hoàn tác
            </button>
            <button onClick={() => shop(undo)}>Thêm vào Đi chợ</button>
          </div>
        )}
      </div>
      {open && (
        <AddFood
          item={open === true ? undefined : open}
          close={() => set(null)}
          discard={(f) => update(f, 'out')}
        />
      )}
    </div>
  )
}
function AddFood({
  item,
  close,
  discard,
}: {
  item?: Food
  close: () => void
  discard: (f: Food) => void
}) {
  const { demo, add, adjust } = useKitchen()
  const recognition = useImageRecognition()
  const [mode, set] = useState(item ? 'expired' : 'choose')
  const [items, update] = useState([food(item?.name ?? '')])
  const [busy, save] = useState(false)
  const [error, fail] = useState(false)
  async function submit(e: FormEvent) {
    e.preventDefault()
    save(true)
    fail(false)
    try {
      if (item) adjust(items)
      else await add(items.map((f) => ({ ...f, name: f.name.trim() })))
      close()
    } catch {
      fail(true)
      save(false)
    }
  }
  const photos = demo
    ? ['Cà rốt', 'Bắp cải', 'Cà chua'].map((n) => food(n))
    : recognition.items?.map((i) => food(i.name, i.suggestedExpiryDate || undefined))
  return (
    <Sheet
      title={
        item
          ? 'Còn dùng được không?'
          : mode === 'photo'
            ? 'Xác nhận nguyên liệu'
            : 'Thêm nguyên liệu'
      }
      close={close}
    >
      {mode === 'expired' && item ? (
        <>
          <p>{item.name} đã quá hạn.</p>
          <button className="choice" onClick={() => set('type')}>
            Còn dùng được, đặt hạn mới
          </button>
          <button
            className="choice danger"
            onClick={() => {
              discard(item)
              close()
            }}
          >
            Bỏ nguyên liệu
          </button>
        </>
      ) : mode === 'choose' ? (
        <>
          <button className="choice" onClick={() => set('type')}>
            <PencilSimple />
            Nhập tên
          </button>
          <label className="choice">
            <Camera />
            Chụp ảnh
            <input
              className="sr-only"
              type="file"
              accept="image/*"
              capture="environment"
              onChange={(e) => {
                const file = e.target.files?.[0]
                if (file) {
                  set('photo')
                  update([])
                  if (!demo) void recognition.recognize(file)
                }
              }}
            />
          </label>
        </>
      ) : mode === 'photo' && !items.length ? (
        <>
          {recognition.loading ? (
            <Notice />
          ) : !photos?.length ? (
            <Notice
              message={recognition.error || 'Chưa nhận ra nguyên liệu'}
              retry={() => {
                recognition.reset()
                set('choose')
              }}
            />
          ) : (
            <>
              <p>
                {demo
                  ? 'Kết quả minh họa, ảnh không được tải lên.'
                  : 'Kiểm tra danh sách trước khi thêm.'}
              </p>
              <button className="choice" onClick={() => update(photos)}>
                Xem {photos.length} nguyên liệu
              </button>
            </>
          )}
        </>
      ) : (
        <form className="stack" onSubmit={submit}>
          {items.map((f, i) => (
            <div key={i} className="stack">
              <label>
                Tên nguyên liệu
                <input
                  autoFocus={!i && !item}
                  required
                  maxLength={100}
                  readOnly={!!item}
                  placeholder="Ví dụ: Cà chua"
                  value={f.name}
                  onChange={(e) =>
                    update(items.map((a, j) => (i === j ? food(e.target.value) : a)))
                  }
                />
              </label>
              <label>
                Hạn dùng dự kiến
                <input
                  type="date"
                  required
                  min={day()}
                  value={f.expiry}
                  onChange={(e) =>
                    update(items.map((a, j) => (i === j ? { ...a, expiry: e.target.value } : a)))
                  }
                />
              </label>
              {mode === 'photo' && (
                <button
                  type="button"
                  className="text-link"
                  onClick={() => update(items.filter((_, j) => i !== j))}
                >
                  Bỏ {f.name}
                </button>
              )}
            </div>
          ))}
          {error && <p role="alert">Không thể lưu. Hãy thử lại.</p>}
          <button disabled={busy || items.some((f) => !f.name.trim())} className="primary">
            {busy ? 'Đang lưu…' : item ? 'Lưu hạn dùng' : 'Thêm vào tủ lạnh'}
          </button>
        </form>
      )}
    </Sheet>
  )
}
