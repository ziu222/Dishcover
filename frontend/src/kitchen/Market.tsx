import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  ArrowUpRight,
  ArrowRight,
  Basket,
  CaretDown,
  Check,
  Copy,
  House,
  Plus,
  ShareNetwork,
  Trash,
  type Icon,
} from '@phosphor-icons/react'
import {
  keyOf,
  kindOf,
  stockKey,
  food,
  type Food,
  type Kind,
  type Line,
  type ListItem,
} from './model'
import { load, useKitchen } from './store'
import { Notice, Sheet } from './ui'
import './market.css'
import './kitchen.css'
import './screens.css'
import './motion.css'

const stores = [
  ['Bách Hóa Xanh', 'https://www.bachhoaxanh.com/tim-kiem?key='],
  ['WinMart', 'https://winmart.vn/tim-kiem?keyword='],
  ['Co.op Online', 'https://cooponline.vn/?s='],
  ['MM Mega Market', 'https://mmpro.vn/catalogsearch/result/?q='],
]
const kinds: [Kind, string, string, Icon][] = [
  ['must', 'Phải mua', '', Basket],
  ['extra', 'Nên mua thêm', 'Thiếu những thứ này vẫn nấu được.', Plus],
  ['low', 'Sắp hết, kiểm tra lại', 'Nhà còn một ít. Xem có đủ dùng không.', House],
]
function Checklist({
  list,
  toggle,
  keep,
  remove,
}: {
  list: Line[]
  toggle: (i: number) => void
  keep?: (i: number) => void
  remove?: (i: number) => void
}) {
  const [open, set] = useState(-1)
  return (
    <>
      {kinds.map(([kind, title, note, Icon]) => {
        const rows = list.filter((l) => kindOf(l) === kind)
        if (!rows.length) return null
        return (
          <section className="group-block" key={kind}>
            <h2>
              <Icon weight="duotone" />
              {title}{' '}
              <small>
                {rows.filter((l) => l.checked).length}/{rows.length}
              </small>
            </h2>
            {note && <p>{note}</p>}
            <div className="paper">
              {rows.map((l) => {
                const i = list.indexOf(l)
                const ask = keep && kind === 'low' && !l.checked
                return (
                  <div className="market-row" key={l.name}>
                    <div className="between">
                      <label>
                        {!ask && (
                          <input
                            type="checkbox"
                            checked={!!l.checked}
                            onChange={() => toggle(i)}
                          />
                        )}
                        <span>
                          <strong>{l.name}</strong>
                          {l.sources.map((s) => (
                            <small key={s}>{s}</small>
                          ))}
                        </span>
                      </label>
                      {remove && (
                        <button
                          className="icon"
                          aria-expanded={i === open}
                          aria-label={'Tùy chọn ' + l.name}
                          onClick={() => set(open === i ? -1 : i)}
                        >
                          <CaretDown />
                        </button>
                      )}
                    </div>
                    {ask && (
                      <div className="ask" role="group" aria-label={l.name}>
                        <button className="outline" onClick={() => keep(i)}>
                          Nhà còn đủ
                        </button>
                        <button className="outline" onClick={() => toggle(i)}>
                          Đã mua
                        </button>
                      </div>
                    )}
                    {remove && open === i && (
                      <div className="stores">
                        <strong>Tìm mua</strong>
                        {stores.map(([name, url]) => (
                          <a
                            key={name}
                            target="_blank"
                            rel="noreferrer"
                            href={url + encodeURIComponent(l.name)}
                          >
                            {name}
                            <ArrowUpRight />
                          </a>
                        ))}
                        <button
                          className="text-link danger"
                          onClick={() => {
                            remove(i)
                            set(-1)
                          }}
                        >
                          <Trash />
                          Xóa
                        </button>
                      </div>
                    )}
                  </div>
                )
              })}
            </div>
          </section>
        )
      })}
    </>
  )
}
function Share({ list, close }: { list: Line[]; close: () => void }) {
  const [message, set] = useState('')
  const [link] = useState(() => {
    const rows = list.map(({ name, sources, review, low, checked }) => ({
      name,
      sources,
      review,
      low,
      checked,
    }))
    return (
      location.origin +
      '/chia-se#' +
      encodeURIComponent(JSON.stringify({ rows, expires: Date.now() + 172800000 }))
    )
  })
  async function share() {
    try {
      if (navigator.share) await navigator.share({ title: 'Danh sách đi chợ', url: link })
      else {
        await navigator.clipboard.writeText(link)
        set('Đã sao chép liên kết.')
      }
    } catch (e) {
      if ((e as Error).name !== 'AbortError') set('Hãy chọn và sao chép liên kết bên trên.')
    }
  }
  return (
    <Sheet close={close} title="Chia sẻ danh sách">
      <div className="stack">
        <p>Liên kết mở bản sao trong 2 ngày. Dấu tick chỉ lưu trên máy người nhận.</p>
        <label>
          Liên kết
          <input readOnly value={link} onFocus={(e) => e.target.select()} />
        </label>
        <button className="primary" onClick={share}>
          <Copy />
          {typeof navigator.share === 'function' ? 'Chia sẻ' : 'Sao chép liên kết'}
        </button>
        <p role="status">{message}</p>
      </div>
    </Sheet>
  )
}
export function Market() {
  const { book, patch, stock, pantry, adjust, url } = useKitchen(),
    nav = useNavigate()
  const { list } = book
  const [sharing, setSharing] = useState(false)
  const [name, type] = useState('')
  const must = list.filter((l) => !l.review)
  const left = must.filter((l) => !l.checked).length
  const got = list.filter((l) => l.checked).length
  const duplicate = list.some((l) => keyOf(name) === keyOf(l.name))
  function toggle(i: number, enough = false) {
    const row = { ...list[i] },
      now = stock[stockKey(row.name)]
    const mark = (f: Food) => f.level + ' ' + f.expiry
    if (!row.checked) {
      const bought: Food =
        enough && now ? { ...now, level: 'plenty' } : food(now?.name || row.name)
      // Chưa đọc được tủ lạnh thì không biết trước đó có gì, nên bỏ tick sẽ không hoàn lại.
      const known = !pantry.loading && !pantry.error
      row.before = known ? now : undefined
      row.receipt = known ? mark(bought) : undefined
      adjust([bought])
    } else if (now && mark(now) === row.receipt) adjust([row.before ?? { ...now, level: 'out' }])
    row.checked = !row.checked
    patch({ list: list.map((l, j) => (j === i ? row : l)) })
  }
  function finish() {
    patch({ list: list.filter((l) => !l.checked) })
    nav(url())
  }
  const addLine = (
    <form
      className="market-add"
      onSubmit={(e) => {
        e.preventDefault()
        if (!name.trim() || duplicate) return
        const item: ListItem = {
          name: name.trim(),
          manual: true,
          days: [],
          review: false,
          sources: [],
        }
        patch({ list: [...list, item] })
        type('')
        e.currentTarget.querySelector('input')?.focus()
      }}
    >
      <div>
        <input
          type="text"
          aria-label="Tên nguyên liệu"
          placeholder={list.length ? 'Thêm vào danh sách…' : 'Ví dụ: Cà chua'}
          required
          maxLength={100}
          value={name}
          onChange={(e) => type(e.target.value)}
        />
        <button
          className={list.length ? 'icon' : 'primary'}
          disabled={!name.trim() || duplicate}
          aria-label="Thêm vào danh sách"
        >
          <Plus weight="bold" />
        </button>
      </div>
      {duplicate && <small role="status">Đã có trong danh sách.</small>}
    </form>
  )
  if (!list.length)
    return (
      <section className="market-empty">
        <img className="stall" src="/assets/kitchen/market.webp" alt="" />
        <div>
          <h1>
            Đi chợ <em>mua gì?</em>
          </h1>
          <p>
            Danh sách đang trống. Thêm nguyên liệu bên dưới hoặc chọn bữa tối để xem những thứ còn
            thiếu.
          </p>
          {addLine}
          <Link className="text-link" to={url()}>
            Xem bữa tối <ArrowRight />
          </Link>
        </div>
      </section>
    )
  const done = (
    <button className="primary" disabled={!got && !!left} onClick={finish}>
      <Check />
      Đi chợ xong
    </button>
  )
  return (
    <div className="market">
      <div className="between title-row">
        <h1>Đi chợ</h1>
        <button className="outline" onClick={() => setSharing(true)}>
          <ShareNetwork />
          Chia sẻ
        </button>
      </div>
      <aside className="market-summary paper">
        <img className="stall" src="/assets/kitchen/market.webp" alt="" />
        <div>
          <h2 aria-live="polite">
            {left ? (
              <>
                Còn <em>{left} thứ</em> phải mua
              </>
            ) : (
              'Đã đủ đồ chính!'
            )}
          </h2>
          {must.length > 0 && (
            <>
              <p>
                Đã mua {must.length - left} / {must.length}
              </p>
              <div className="progress" aria-hidden="true">
                <i style={{ transform: `scaleX(${1 - left / must.length})` }} />
              </div>
            </>
          )}
          <div className="desktop-only">{done}</div>
        </div>
      </aside>
      <section className="market-list">
        <p>Tick món đã mua, Larder tự thêm vào Tủ lạnh.</p>
        {addLine}
        <Checklist
          list={list}
          toggle={toggle}
          keep={(i) => toggle(i, true)}
          remove={(i) => patch({ list: list.filter((_, j) => j !== i) })}
        />
        <div className="actions mobile-only">{done}</div>
      </section>
      {sharing && <Share list={list} close={() => setSharing(false)} />}
    </div>
  )
}

function readSnapshot() {
  try {
    const { rows, expires } = JSON.parse(decodeURIComponent(location.hash.slice(1)))
    if (
      !Number.isFinite(expires) ||
      !Array.isArray(rows) ||
      rows.length > 500 ||
      !rows.every(
        (l) =>
          typeof l?.name === 'string' &&
          typeof l.review === 'boolean' &&
          Array.isArray(l.sources) &&
          l.sources.every((s: unknown) => typeof s === 'string'),
      )
    )
      return null
    return { rows: rows as Line[], expires: expires as number }
  } catch {
    return null
  }
}
export function Shared() {
  const [snapshot] = useState(readSnapshot)
  const key = 'larder.copy.' + snapshot?.expires
  const [checked, set] = useState(() =>
    load<boolean[]>(key, snapshot?.rows.map((l) => !!l.checked) ?? []),
  )
  const [time, tick] = useState(Date.now)
  useEffect(() => {
    const timer = setInterval(() => tick(Date.now()), 5000)
    return () => clearInterval(timer)
  }, [])
  return (
    <div className="kitchen">
      <main className="workspace shared">
        {!snapshot || time >= snapshot.expires ? (
          <Notice message="Liên kết đã hết hạn">
            <p>Hãy nhờ người gửi chia sẻ lại danh sách.</p>
          </Notice>
        ) : (
          <>
            <h1>Danh sách đi chợ</h1>
            <p className="hint">Chỉ tick khi đồ đã về đến nhà. Dấu tick lưu trên máy này.</p>
            <Checklist
              list={snapshot.rows.map((l, i) => ({ ...l, checked: checked[i] }))}
              toggle={(i) => {
                const next = checked.map((v, j) => (i === j ? !v : v))
                set(next)
                localStorage.setItem(key, JSON.stringify(next))
              }}
            />
          </>
        )}
      </main>
    </div>
  )
}
