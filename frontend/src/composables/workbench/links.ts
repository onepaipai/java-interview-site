import type { Ref } from 'vue';
import { parseHash } from '../../lib/navigation';

export interface LinkScope {
  category: Ref<string>;
  search: Ref<string>;
  difficulty: Ref<string>;
  mastery: Ref<string>;
  favorite: Ref<boolean>;
  page: Ref<number>;
  acceptedHash: Ref<string>;
}

/** URL builders for question routes, derived from the current list scope. */
export function createLinks(scope: LinkScope) {
  function params(p = scope.page.value) {
    const q = new URLSearchParams();
    if (scope.category.value) {
      q.set('module', scope.category.value);
    }
    if (scope.search.value.trim()) {
      q.set('search', scope.search.value.trim());
    }
    if (scope.difficulty.value) q.set('difficulty', scope.difficulty.value);
    if (scope.mastery.value) q.set('mastery', scope.mastery.value);
    if (scope.favorite.value) q.set('favorite', '1');
    if (p > 1) {
      q.set('page', String(p));
    }
    return q;
  }
  function listLink(p = scope.page.value) {
    const q = params(p);
    if (scope.category.value) q.delete('module');
    const source = parseHash(scope.acceptedHash.value);
    const weak = source.searchParams.get('weak') === '1';
    const global = source.searchParams.get('global') === '1';
    if (weak) q.set('weak', '1');
    if (global) q.set('global', '1');
    const hasFilter = Boolean(
      scope.search.value.trim() ||
      scope.difficulty.value ||
      scope.mastery.value ||
      scope.favorite.value,
    );
    return (
      (weak
        ? '#/search'
        : scope.category.value
          ? '#/module/' + scope.category.value
          : hasFilter
            ? '#/search'
            : '#/catalog') + (q.size ? '?' + q : '')
    );
  }
  function questionLink(id: number, p = scope.page.value) {
    const q = params(p);
    const source = parseHash(scope.acceptedHash.value);
    if (
      !scope.category.value &&
      (scope.search.value.trim() ||
        scope.difficulty.value ||
        scope.mastery.value ||
        scope.favorite.value)
    ) {
      q.set('global', '1');
    }
    if (source.searchParams.get('weak') === '1') q.set('weak', '1');
    // global 不从来源 URL 继承：兜底定位退回模块后上下文已是模块，带上它会让刷新时又回到全库范围
    return '#/question/' + id + (q.size ? '?' + q : '');
  }
  return { params, listLink, questionLink };
}
