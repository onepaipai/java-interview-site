export const PAGE_SIZE = 15;

const ROUTE_BASE = 'http://zhixu.local';

/** 解析哈希路由（如 #/search?weak=1）：必须先去掉 # 再解析，否则 ? 后的参数落在 fragment 里读不到。 */
export function parseHash(hash: string) {
  return new URL(hash.replace(/^#/, '') || '/catalog', ROUTE_BASE);
}

export function normalizePage(value: string | null): number {
  const page = Number(value);
  return Number.isSafeInteger(page) && page > 0 ? Math.min(page, 100000) : 1;
}

export function pageWithinTotal(page: number, total: number): number {
  return Math.min(page, Math.max(1, Math.ceil(total / PAGE_SIZE)));
}
