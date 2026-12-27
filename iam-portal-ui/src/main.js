// 门户主 SPA 装配：共享层全部由 @sh/ui-core 承担（改造自旧全量手工装配）
import {createAdminApp} from '@sh/ui-core'
import {i18n} from 'kite-captcha-vue'
import {runtimeEnv} from '../env.js'
import {constantRoutes, views} from './router'

const {app} = createAdminApp({
  env: runtimeEnv,
  routes: constantRoutes,
  views,
  // 门户白名单：登录页与注册页免登录直达（/login 为门户自持路由，须在 whiteList 声明）
  whiteList: ['/login', '/register'],
  menuSource: 'remote'
})

// kite-captcha-vue 组件运行时依赖 vue-i18n（dist 无条件 import 且其内置 i18n 实例需 app 装配），
// 装配须在同步代码内完成——路由初始导航在微任务中解析，登录页组件创建晚于此行
app.use(i18n)
