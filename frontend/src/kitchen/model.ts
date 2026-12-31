import type { DietaryPreference, RecipeDetail, RecipeIngredient, RecipeSummary } from '../types'
import catalog from '../../../common/src/main/resources/ingredient-catalog.json'
import seed from '../../../recipe/src/main/resources/seed/recipes-vn.json'

export type Level = 'plenty' | 'low' | 'out'
export type Food = { name: string; expiry: string; level: Level }
export type Stock = Record<string, Food>
export type Meal = { ids: string[]; people: number; cooked?: boolean }
// review: thiếu vẫn nấu được. low: nhà còn một ít.
export type Line = {
  name: string
  review: boolean
  low?: boolean
  sources: string[]
  checked?: boolean
}
export type ListItem = Line & { days: string[]; manual?: boolean; before?: Food; receipt?: string }
export type Notebook = {
  stock: Stock
  meals: Record<string, Meal>
  // Món thêm từ Tìm món, ngoài thực đơn gợi ý. Giữ cả công thức để mở lại không phải tải.
  extra?: RecipeDetail[]
  list: ListItem[]
  prefs: DietaryPreference[]
  calories?: number
  name?: string
  avatar?: string
}

// Giống VietnameseTextNormalizer ở backend, để khóa hai bên khớp nhau.
export const keyOf = (s: string) =>
  s
    .toLowerCase()
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .replaceAll('đ', 'd')
    .replace(/[^a-z0-9]+/g, ' ')
    .trim()
export function day(offset = 0) {
  const d = new Date()
  d.setDate(d.getDate() + offset)
  return [
    d.getFullYear(),
    String(d.getMonth() + 1).padStart(2, '0'),
    String(d.getDate()).padStart(2, '0'),
  ].join('-')
}
export const soon = (f: Food) => f.expiry && f.expiry <= day(2)
export const expired = (f: Food) => !!f.expiry && f.expiry < day()
// Từ điển dùng chung với backend: hạn dùng, nhóm nguyên liệu và nhóm dị ứng.
type Entry = (typeof catalog)[number]
const dictionary = new Map<string, Entry>([
  ...catalog.flatMap((e) => e.aliases.map((a) => [keyOf(a), e] as const)),
  ...catalog.map((e) => [e.normalizedName, e] as const),
])
export const lookup = (name: string) => dictionary.get(keyOf(name))
// Mỗi nguyên liệu một dòng trong tủ: "Cà chua bi" và "Cà chua" dùng chung khóa.
export const stockKey = (name: string) => lookup(name)?.normalizedName ?? keyOf(name)
export const food = (
  name: string,
  expiry = day(lookup(name)?.shelfLifeDays ?? 7),
  level: Level = 'plenty',
): Food => ({ name, expiry, level })
export function initial(demo: boolean): Notebook {
  const names = [
    'Rau muống',
    'Trứng gà',
    'Cà chua',
    'Tỏi',
    'Nước mắm',
    'Hành tím',
    'Hành lá',
    'Bí đỏ',
    'Gừng',
  ]
  return {
    stock: demo
      ? Object.fromEntries(
          names.map((name, i) => [
            stockKey(name),
            food(name, day(i < 3 ? Math.min(i + 1, 2) : i + 3), i === 2 ? 'low' : 'plenty'),
          ]),
        )
      : {},
    prefs: [],
    meals: {},
    list: [],
  }
}

export const groups = ['Món mặn', 'Món canh', 'Món rau', 'Món đơn']
export const slugs = [
  'thit-kho-tau',
  'canh-chua-ca-loc',
  'rau-muong-xao-toi',
  'dau-hu-sot-ca-chua',
  'canh-bi-do-nau-tom',
  'ga-kho-gung',
  'com-chien-trung',
  'canh-cai-thao-thit-bam',
  'ca-kho-to',
  'trung-chien-ca-chua',
]
export const group = (r: RecipeSummary) => {
  const existing = [0, 1, 2, 0, 1, 0, 3, 1, 0, 0][slugs.indexOf(r.slug)]
  if (existing !== undefined) return existing
  if (r.tags.some((t) => ['món canh', 'món súp'].includes(t))) return 1
  if (r.tags.some((t) => ['món rau', 'món chay'].includes(t))) return 2
  if (r.tags.some((t) => ['cơm và bún mì', 'xôi và cháo', 'món bánh', 'món chè', 'món lẩu', 'tráng miệng'].includes(t))) return 3
  return 0
}
export const imageUrl = (r: RecipeSummary) =>
  slugs.includes(r.slug) ? '/assets/kitchen/' + r.slug + '.webp' : r.imageUrl
export const samples: RecipeDetail[] = seed
  .map((r) => ({
    id: r._id,
    name: r.name,
    slug: r.slug,
    cookTimeMinutes: r.cook_time_minutes,
    difficulty: r.difficulty as RecipeDetail['difficulty'],
    tags: r.tags,
    imageUrl: r.image_url,
    dietaryFlags: r.dietary_flags,
    servings: r.servings,
    prepTimeMinutes: r.prep_time_minutes,
    cookingTimeMinutes: r.cooking_time_minutes,
    sources: r.sources.map((s) => ({ title: s.title, url: s.url, accessedAt: s.accessed_at })),
    sourceNote: r.source_note,
    catalogVersion: r.catalog_version,
    nutrition: null,
    videoUrl: null,
    ingredients: r.ingredients.map((i) => ({ ...i, normalizedName: i.normalized_name })),
    steps: r.steps.map((s) => ({ ...s, durationMinutes: s.duration_minutes })),
  }))
  .sort((a, b) => (slugs.indexOf(a.slug) < 0 ? 100 : slugs.indexOf(a.slug)) -
    (slugs.indexOf(b.slug) < 0 ? 100 : slugs.indexOf(b.slug)))

export const allergies = [
  'Hải sản',
  'Cá',
  'Trứng',
  'Sữa',
  'Đậu phộng',
  'Đậu nành',
  'Mè',
  'Gluten',
  'Hạt',
]
export function household(prefs: DietaryPreference[]) {
  const v = prefs.find((p) => p.type === 'HOUSEHOLD_SIZE')?.value
  return v === 'Trên 4 người' ? 5 : v === '3 – 4 người' ? 4 : parseInt(v || '') || 2
}
const allergyGroups: Record<string, string[]> = {
  'hai san': ['hai_san', 'ca'],
  ca: ['ca'],
  trung: ['trung'],
  sua: ['sua'],
  'dau phong': ['dau_phong'],
  'dau nanh': ['dau_nanh'],
  me: ['me'],
  gluten: ['gluten'],
  hat: ['hat'],
}
const flagGroups: [string, string[], string][] = [
  ['contains_seafood', ['ca', 'hai_san'], 'hải sản'],
  ['contains_dairy', ['sua'], 'sữa'],
  ['contains_egg', ['trung'], 'trứng'],
  ['contains_gluten', ['gluten'], 'gluten'],
  ['contains_sesame', ['me'], 'mè'],
  ['contains_soy', ['dau_nanh'], 'đậu nành'],
  ['contains_peanut', ['dau_phong'], 'đậu phộng'],
  ['contains_nuts', ['hat', 'dau_phong'], 'các loại hạt'],
]
// Bản sao của DietSafety.java để cảnh báo trên trang công thức và lọc bản xem thử. Đổi quy tắc bên đó
// thì đổi ở đây. Bữa gợi ý thật vẫn do Matching lọc.
export function conflicts(r: RecipeDetail, prefs: DietaryPreference[]) {
  const has = (type: string) => prefs.filter((p) => p.type === type).map((p) => p.value)
  const avoid = has('ALLERGY'),
    diet = has('DIET').map(keyOf),
    sauce = has('ALLERGY_EXCEPTION').length > 0
  const reasons = new Set<string>()
  const items = r.ingredients.map((i) => ({
    name: i.name,
    entry: dictionary.get(i.normalizedName),
  }))
  const hit = (a: string[], b: string[]) => a.some((x) => b.includes(x))
  if (avoid.length) {
    const groups = avoid.flatMap((a) => allergyGroups[keyOf(a)] ?? lookup(a)?.allergenGroups ?? [])
    for (const a of avoid)
      if (!allergyGroups[keyOf(a)] && !lookup(a)) reasons.add(a + ' (chưa nhận ra)')
    for (const { name, entry } of items) {
      if (!entry) reasons.add(name + ' (chưa rõ thành phần)')
      else {
        const fishless = sauce && ['nuoc mam', 'dau hao'].includes(entry.normalizedName)
        const own = entry.allergenGroups.filter((g) => !fishless || !['ca', 'hai_san'].includes(g))
        if (hit(own, groups) || avoid.some((a) => lookup(a) === entry)) reasons.add(name)
      }
    }
    for (const [flag, wanted, label] of flagGroups)
      if (
        r.dietaryFlags.includes(flag) &&
        hit(wanted, groups) &&
        !items.some((i) => i.entry && hit(i.entry.allergenGroups, wanted))
      )
        reasons.add(label)
  }
  if (diet.length) {
    const vegan = diet.includes('thuan chay')
    for (const { name, entry } of items)
      if (
        entry &&
        (entry.category === 'thit' ||
          hit(
            entry.allergenGroups,
            vegan ? ['ca', 'hai_san', 'trung', 'sua'] : ['ca', 'hai_san'],
          ) ||
          ['nuoc dung ga', 'nuoc dung heo', 'pate'].includes(entry.normalizedName) ||
          (vegan && entry.normalizedName === 'mat ong'))
      )
        reasons.add(name)
    const bad = [
      'contains_meat',
      'contains_seafood',
      ...(vegan ? ['contains_dairy', 'contains_egg'] : []),
    ]
    if (
      !reasons.size &&
      (!hit(r.dietaryFlags, vegan ? ['vegan'] : ['vegan', 'vegetarian']) ||
        hit(r.dietaryFlags, bad))
    )
      reasons.add(vegan ? 'chưa có nhãn thuần chay' : 'chưa có nhãn ăn chay')
  }
  return [...reasons]
}

export function status(i: RecipeIngredient, stock: Stock) {
  const f = stock[stockKey(i.name)]
  if (!f && ['duong', 'muoi', 'dau an', 'tieu', 'hat nem', 'nuoc'].includes(keyOf(i.name))) return 'plenty'
  return !f || expired(f) ? 'out' : f.level
}
export function needs(dishes: RecipeDetail[], stock: Stock, people: number) {
  const lines = new Map<string, Line>()
  for (const r of dishes)
    for (const i of r.ingredients) {
      const level = status(i, stock)
      if (level === 'plenty') continue
      const k = keyOf(i.name)
      const row = lines.get(k) ?? {
        name: i.name,
        review: true,
        low: level === 'low',
        sources: [] as string[],
      }
      if (level === 'out' && i.essential) row.review = false
      const amount = r.servings && i.amount ? +((i.amount * people) / r.servings).toFixed(1) : null
      row.sources.push(r.name + (amount ? ' · ' + amount + ' ' + (i.unit || '') : ''))
      lines.set(k, row)
    }
  return [...lines.values()].sort((a, b) => Number(a.review) - Number(b.review))
}
export type Kind = 'must' | 'extra' | 'low'
export const kindOf = (l: Line): Kind => (!l.review ? 'must' : l.low ? 'low' : 'extra')
export const names = (lines: Line[], kind: Kind) =>
  lines.filter((l) => kindOf(l) === kind).map((l) => l.name)
// Mọi màn dùng chung câu này để không chỗ báo đủ, chỗ báo thiếu.
export function shortage(lines: Line[]) {
  const must = names(lines, 'must').length,
    extra = names(lines, 'extra').length
  if (must) return 'Thiếu ' + must + ' thứ chính'
  return extra ? 'Thiếu ' + extra + ' thứ phụ, vẫn nấu được' : 'Đủ đồ'
}
export function mergeList(old: ListItem[], lines: Line[], date: string) {
  const list = old
    .map((l) => ({ ...l, days: l.days.filter((d) => d !== date) }))
    .filter((l) => l.manual || l.checked || l.days.length)
  for (const line of lines) {
    const found = list.find((l) => keyOf(l.name) === keyOf(line.name))
    if (found) {
      found.review &&= line.review
      found.low = line.low
      found.sources = [...new Set([...found.sources, ...line.sources])]
      found.days = [...new Set([...found.days, date])]
    } else list.push({ ...line, days: [date] })
  }
  return list
}
// Bữa đã có thì thêm vào, chưa có thì mở bữa mới. Danh sách đi chợ đang có của ngày đó giữ nguyên.
export function addToMeal(
  book: Notebook,
  r: RecipeDetail,
  date: string,
  stock: Stock,
  people: number,
): Partial<Notebook> {
  const meal = book.meals[date] ?? { ids: [], people }
  const meals = { ...book.meals, [date]: { ...meal, ids: [...new Set([...meal.ids, r.id])] } }
  const used = Object.keys(meals).flatMap((d) => (d >= day() ? meals[d].ids : []))
  return {
    meals,
    extra: [...(book.extra ?? []).filter((x) => x.id !== r.id), r].filter((x) =>
      used.includes(x.id),
    ),
    list: mergeList(
      book.list,
      [...book.list.filter((l) => l.days.includes(date)), ...needs([r], stock, meal.people)],
      date,
    ),
  }
}
