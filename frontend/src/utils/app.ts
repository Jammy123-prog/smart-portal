import type { Router } from 'vue-router'
import type { PortalApp } from '@/types'

/** 门户内部的页面（如周报助手），地址以 / 开头，在页签内打开 */
export function isInternal(app: PortalApp) {
  return app.openMode === 'INTERNAL' || app.url.startsWith('/')
}

/** 在当前窗口内打开站内页面 */
export function openInternal(router: Router, app: PortalApp) {
  router.push(app.url)
}
