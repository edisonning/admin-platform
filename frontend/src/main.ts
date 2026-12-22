import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { ElMessage } from 'element-plus/es/components/message/index'
import 'element-plus/theme-chalk/base.css'
import 'element-plus/theme-chalk/el-button.css'
import 'element-plus/theme-chalk/el-message.css'
import './style.css'
import App from './App.vue'
import { createAppRouter } from '@/router'
import { useSessionStore } from '@/stores/session'
import { configureRequest } from '@/utils/request'

const app = createApp(App)
const pinia = createPinia()
const session = useSessionStore(pinia)
const router = createAppRouter(session)

configureRequest({
  getToken: () => session.token,
  onUnauthorized() {
    const redirect = router.currentRoute.value.fullPath
    session.clear()
    void router.replace({ path: '/login', query: { redirect } })
  },
  notify(message) {
    ElMessage.error(message)
  },
})

app.use(pinia).use(router).mount('#app')

// A cached document can outlive its login. Remove private DOM before the
// browser freezes it, then restore through the normal deep-link guard.
window.addEventListener('pagehide', event => {
  if (event.persisted) app.unmount()
})
window.addEventListener('pageshow', event => {
  if (event.persisted) window.location.reload()
})
