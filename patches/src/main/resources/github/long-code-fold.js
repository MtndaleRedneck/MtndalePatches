/* Original DOM-only feature for GitHub's displayed markdown. No browser bridge or network requests. */
const mtndaleCodeBlocks = (() => {
  const limit = 22
  const maxBlocks = 60
  const entries = new WeakMap()

  function enabledBlocks(content) {
    const decorated = []
    let scanned = 0
    for (const block of content.querySelectorAll('pre')) {
      if (++scanned > maxBlocks) break
      if (block.closest('.js-suggested-changes-blob, table, details')) continue
      if (!block.querySelector(':scope > code') && !block.parentElement.classList.contains('highlight')) continue
      if (block.querySelector('a, button, input, textarea, select, [tabindex], [contenteditable]')) continue
      const source = block.textContent
      if (source.length > 512 * 1024) continue
      const count = source.split('\n').length - (source.endsWith('\n') ? 1 : 0)
      if (count > limit) decorated.push({block, count, source})
    }
    return decorated
  }

  function setState(item, isOpen) {
    item.isOpen = isOpen
    item.block.classList.toggle('mtndale-folded-code', !isOpen)
    item.button.setAttribute('aria-expanded', String(isOpen))
    item.button.textContent = isOpen ? 'Fold code block' : `Show all ${item.count} lines`
  }

  function restoreState(content, id, html, markupIsExact) {
    const previous = entries.get(content)
    if (previous) previous.observer.disconnect()
    const items = enabledBlocks(content)
    const occurrences = new Map()
    for (const item of items) {
      const occurrence = occurrences.get(item.source) || 0
      occurrences.set(item.source, occurrence + 1)
      item.index = occurrence
      const wasOpen = previous && previous.id === id && previous.items.some(old => old.source === item.source && old.index === occurrence && old.isOpen)
      item.button = document.createElement('button')
      item.button.type = 'button'
      item.button.className = 'mtndale-code-toggle'
      item.block.before(item.button)
      setState(item, Boolean(wasOpen))
      item.button.addEventListener('click', () => {
        const current = entries.get(content)
        if (current) invalidateFromRecords(current, current.observer.takeRecords())
        setState(item, !item.isOpen)
        if (current) current.observer.takeRecords()
      })
    }
    const observer = new MutationObserver(records => invalidateFromRecords(current, records))
    const current = {observer, items, id, html, trustedMarkup: markupIsExact && items.length > 0}
    entries.set(content, current)
    observer.observe(content, {childList: true, subtree: true, attributes: true, characterData: true})
  }

  function invalidateFromRecords(current, records) {
    if (records.length > 0) current.trustedMarkup = false
  }

  function matchesDecorated(content, id, html) {
    const current = entries.get(content)
    if (!current || current.id !== id || current.html !== html) return false
    invalidateFromRecords(current, current.observer.takeRecords())
    return current.trustedMarkup
  }

  return {matchesDecorated, restoreState}
})()
