import { createContext, useContext, useState, useEffect, useRef, type ReactNode } from 'react'
import { useAuth } from '../auth/AuthContext'
import { api, fetchAllPages } from '../lib/api'
import type {
  CalorieGoal,
  DietaryPreference,
  InventoryItem,
  RecipeDetail,
  RecipeSummary,
  RecipeMatch,
} from '../types'
import {
  conflicts,
  food,
  initial,
  keyOf,
  lookup,
  stockKey,
  samples,
  slugs,
  type Notebook,
  type Food,
  type Level,
  type Stock,
} from './model'

const inventory = '/inventory-service/inventory/items'
const profile = '/user-service/users/me'
const recipes = '/recipe-service/recipes'
const ingredientNames = new Map(
  samples.flatMap((r) => r.ingredients.map((i) => [keyOf(i.name), i.name] as const)),
)
// Tên gõ không dấu thì hiện tên chuẩn; đã có dấu thì giữ nguyên ("bò" không thành "Bơ").
function accented(name: string) {
  const canonical = lookup(name)?.canonicalName
  const plain = name.trim().toLowerCase() === keyOf(name)
  return canonical && plain && keyOf(canonical) === keyOf(name) ? canonical : name
}
const toStock = (items: InventoryItem[]): Stock =>
  Object.fromEntries(
    items.map((item) => [
      stockKey(item.ingredientName),
      food(
        ingredientNames.get(keyOf(item.ingredientName)) || accented(item.ingredientName),
        item.expiryDate || '',
        item.level.toLowerCase() as Level,
      ),
    ]),
  )
const unsaved = 'Chưa lưu được tủ lạnh. Hãy thử lại.'
export function load<T>(key: string, fallback: T): T {
  try {
    return JSON.parse(localStorage.getItem(key) ?? 'null') ?? fallback
  } catch {
    return fallback
  }
}
function useRemote<T>(skip: boolean, initialValue: T, request: () => Promise<T>) {
  const [state, set] = useState({ value: initialValue, error: false, loading: !skip })
  const [retry, reload] = useState(0)
  useEffect(() => {
    if (skip) return
    let live = true
    set((s) => ({ ...s, loading: true }))
    request()
      .then((value) => {
        if (live) set({ value, error: false, loading: false })
      })
      .catch(() => {
        if (live) set((s) => ({ ...s, error: true, loading: false }))
      })
    return () => {
      live = false
    }
  }, [skip, retry])
  return {
    ...state,
    reload: () => reload((n) => n + 1),
    replace: (value: T) => set({ value, error: false, loading: false }),
    update: (change: (value: T) => T) => set((s) => ({ ...s, value: change(s.value) })),
  }
}
function useData(demo: boolean) {
  const auth = useAuth()
  const storageKey = 'larder.kitchen.1.' + (demo ? 'preview' : auth.user!.id)
  const [book, setBook] = useState(() => load(storageKey, initial(demo)))
  const [failure, fail] = useState('')
  useEffect(() => {
    try {
      localStorage.setItem(storageKey, JSON.stringify(book))
    } catch {
      fail('Không thể lưu thay đổi trên trình duyệt này.')
    }
  }, [storageKey, book])
  const pantry = useRemote<Stock>(demo, {}, async () =>
    toStock(await api<InventoryItem[]>(inventory)),
  )
  const preferences = useRemote<DietaryPreference[]>(demo, [], () =>
    api(profile + '/dietary-preferences'),
  )
  const goal = useRemote<CalorieGoal | undefined>(demo, undefined, () =>
    api(profile + '/calorie-goal'),
  )
  const base = useRemote<RecipeDetail[]>(demo, demo ? samples : [], async () => {
    const result = await Promise.all(
      samples.filter((r) => slugs.includes(r.slug)).map(async (r) => {
        try {
          return await api<RecipeDetail>(recipes + '/' + r.id)
        } catch (e) {
          if ((e as { status?: number }).status === 404) return null
          throw e
        }
      }),
    )
    return result.filter((r): r is RecipeDetail => !!r && slugs.includes(r.slug))
  })
  const menu = {
    ...base,
    value: [
      ...base.value,
      ...(book.extra ?? []).filter((x) => !base.value.some((r) => r.id === x.id)),
    ],
  }
  const stock = demo ? book.stock : pantry.value
  const prefs = demo ? book.prefs : preferences.value
  function patch(fields: Partial<Notebook>) {
    setBook((b) => ({ ...b, ...fields }))
  }
  // Lần lượt từng lời gọi, để bấm nhanh "Sắp hết" rồi "Hết" thì máy chủ cũng nhận đúng thứ tự.
  const queue = useRef<Promise<unknown>>(Promise.resolve())
  function send(method: 'POST' | 'PATCH', path: string, items: object[]) {
    const sent = queue.current.then(() =>
      api<InventoryItem[]>(inventory + path, { method, body: { items } }),
    )
    queue.current = sent.catch(() => {})
    return sent
  }
  function adjust(foods: Food[]) {
    const merge = (s: Stock) => ({
      ...s,
      ...Object.fromEntries(foods.map((f) => [stockKey(f.name), f])),
    })
    if (demo) {
      setBook((b) => ({ ...b, stock: merge(b.stock) }))
      return
    }
    const unread = pantry.loading || pantry.error
    pantry.update(merge)
    send(
      'PATCH',
      '/levels',
      foods.map((f) => ({
        ingredientName: f.name,
        level: f.level.toUpperCase(),
        expiryDate: f.expiry || null,
      })),
    ).then(
      () => {
        fail((old) => (old === unsaved ? '' : old))
        // Lần đọc trước lỗi, hoặc còn đang chạy và có thể trả về mức trước khi đổi.
        if (unread) pantry.reload()
      },
      () => {
        fail(unsaved)
        pantry.reload()
      },
    )
  }
  async function add(foods: Food[]) {
    if (demo) {
      adjust(foods)
      return
    }
    const rows = await send(
      'POST',
      '/batch',
      foods.map((f) => ({ ingredientName: f.name, expiryDate: f.expiry || null })),
    )
    pantry.update((s) => ({ ...s, ...toStock(rows) }))
  }
  async function savePrefs(next: DietaryPreference[]) {
    if (demo) {
      patch({ prefs: next })
      return
    }
    const equal = (a: DietaryPreference, b: DietaryPreference) =>
      a.type === b.type && a.value === b.value
    try {
      const saved = []
      for (const p of next) {
        const old = prefs.find((v) => equal(v, p))
        saved.push(
          old ??
            (await api<DietaryPreference>(profile + '/dietary-preferences', {
              method: 'POST',
              body: { type: p.type, value: p.value },
            })),
        )
      }
      for (const p of prefs)
        if (!next.some((v) => equal(v, p)))
          await api(profile + '/dietary-preferences/' + p.id, { method: 'DELETE' })
      preferences.replace(saved)
    } catch (e) {
      preferences.reload()
      throw e
    }
  }
  async function saveGoal(calorieTarget: number) {
    if (demo) {
      patch({ calories: calorieTarget })
      return
    }
    const body = {
      ...(goal.value ?? { proteinTarget: 110, carbTarget: 250, fatTarget: 70 }),
      calorieTarget,
    }
    goal.replace(await api(profile + '/calorie-goal', { method: 'PUT', body }))
  }
  const user = demo
    ? {
        fullName: book.name || 'Minh Anh',
        avatarUrl: book.avatar || '',
        role: 'USER',
        email: 'Bản xem thử',
      }
    : auth.user!
  return {
    user,
    demo,
    storageKey,
    book,
    patch,
    stock,
    pantry,
    preferences,
    prefs,
    menu,
    goal,
    add,
    adjust,
    savePrefs,
    saveGoal,
    saveUser: async (fullName: string, avatarUrl: string) =>
      demo
        ? patch({ name: fullName, avatar: avatarUrl })
        : auth.updateProfile({ fullName, avatarUrl }),
    logout: auth.logout,
    url: (path = '') => (demo ? '/xem-thu' : '') + path || '/',
    failure,
    dismiss: () => fail(''),
  }
}
const Context = createContext<ReturnType<typeof useData> | null>(null)
export function KitchenProvider({ demo, children }: { demo: boolean; children: ReactNode }) {
  const data = useData(demo)
  return <Context.Provider value={data}>{children}</Context.Provider>
}
export function useKitchen() {
  return useContext(Context)!
}
export function useCatalog() {
  const { demo } = useKitchen()
  return useRemote<RecipeSummary[]>(demo, demo ? samples : [], () =>
    fetchAllPages(recipes, { sort: 'name,asc' }),
  )
}
// For real profiles, only use recipes cleared by Matching's DietSafety.
export function useSuggestions() {
  const { demo, prefs, menu } = useKitchen()
  const restricted = !demo && prefs.some((p) => p.type === 'ALLERGY' || p.type === 'DIET')
  const matches = useRemote<RecipeMatch[]>(!restricted, [], () =>
    api('/matching-service/matching/suggestions', { params: { topN: 20 } }),
  )
  const cleared = (r: RecipeDetail) =>
    demo
      ? !conflicts(r, prefs).length
      : !restricted || matches.value.some((m) => m.recipeId === r.id)
  const candidates = menu.value.filter(cleared)
  return {
    ...matches,
    candidates,
    cleared,
    loading: restricted && matches.loading,
    error: restricted && matches.error,
  }
}
export function useDish(id: string) {
  const { demo, menu } = useKitchen()
  const cached = menu.value.find((s) => s.id === id)
  const dish = useRemote<RecipeDetail | undefined>(demo || !!cached, cached, () =>
    api(recipes + '/' + encodeURIComponent(id)),
  )
  return cached ? { ...dish, value: cached, loading: false, error: false } : dish
}
