/** Format historical labels for display without rewriting fixed declarations or saved snapshots. */
export function strategyText(value = ''): string {
  return value.replace(/稳定编码/g, '编码').replace(/草稿修订(?!号)/g, '草稿修订号');
}
