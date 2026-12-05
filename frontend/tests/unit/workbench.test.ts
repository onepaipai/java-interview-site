import { describe, expect, it } from 'vitest';
import { ref } from 'vue';
import { useQuestionEditor } from '../../src/composables/useQuestionEditor';
import { useQuestionList } from '../../src/composables/useQuestionList';
import { createLinks } from '../../src/composables/workbench/links';
import type { Question } from '../../src/lib/types';

describe('question state boundaries', () => {
  it('keeps the review queue route in list and question links', () => {
    // 队列页与题目页的链接都必须带着 weak=1，否则复习模式在第一步就丢失
    const links = createLinks({
      category: ref(''),
      search: ref(''),
      difficulty: ref(''),
      mastery: ref(''),
      favorite: ref(false),
      page: ref(1),
      acceptedHash: ref('#/search?weak=1'),
    });
    expect(links.listLink()).toBe('#/search?weak=1');
    expect(links.questionLink(7)).toBe('#/question/7?weak=1');
  });
  it('drops the stale global flag once a question resolves into its module', () => {
    // 兜底定位把题目退回模块后，规范链接不能再带来源 URL 的 global=1
    const links = createLinks({
      category: ref('2'),
      search: ref(''),
      difficulty: ref(''),
      mastery: ref(''),
      favorite: ref(false),
      page: ref(1),
      acceptedHash: ref('#/question/1?global=1&search=失效搜索'),
    });
    expect(links.questionLink(1)).toBe('#/question/1?module=2');
  });
  it('preserves the original edit version and detects unsaved changes', () => {
    const editor = useQuestionEditor(ref('2'), ref([]));
    const question = {
      id: 7,
      category_id: 2,
      title: '原题',
      answer: '原答案',
      version: 12,
    } as Question;
    editor.startEdit(question);
    expect(editor.dirty.value).toBe(false);
    editor.answer.value = '本地草稿';
    expect(editor.dirty.value).toBe(true);
    expect(editor.editing.value?.version).toBe(12);
    expect(question.answer).toBe('原答案');
    editor.startEdit(null);
    expect(editor.answer.value).toBe('');
    expect(editor.dirty.value).toBe(false);
  });
  it('uses server excerpts without requiring full answers or notes', () => {
    const list = useQuestionList();
    list.items.value = [
      {
        id: 1,
        title: 'Raft',
        category_id: 2,
        category: '分布式',
        preview: '日志匹配',
        answered: true,
      } as never,
    ];
    expect(list.questionPreviews.value.get(1)).toBe('日志匹配');
    expect(list.searchGroups.value[0].name).toBe('分布式');
    expect(list.items.value[0]).not.toHaveProperty('answer');
  });
});
