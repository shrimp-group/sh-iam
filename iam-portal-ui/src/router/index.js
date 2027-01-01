import {Layout} from '@sh/ui-core'

/**
 * Note: 路由配置项
 *
 * hidden: true                     // 当设置 true 的时候该路由不会再侧边栏出现 如401，login等页面，或者如一些编辑页面/edit/1
 * alwaysShow: true                 // 当你一个路由下面的 children 声明的路由大于1个时，自动会变成嵌套的模式--如组件页面
 *                                  // 只有一个时，会将那个子路由当做根路由显示在侧边栏--如引导页面
 *                                  // 若你想不管路由下面的 children 声明的个数都显示你的根路由
 *                                  // 你可以设置 alwaysShow: true，这样它就会忽略之前定义的规则，一直显示根路由
 * redirect: noRedirect             // 当设置 noRedirect 的时候该路由在面包屑导航中不可被点击
 * name:'router-name'               // 设定路由的名字，一定要填写不然使用<keep-alive>时会出现各种问题
 * query: '{"id": 1, "name": "ry"}' // 访问路由的默认传递参数
 * roles: ['admin', 'common']       // 访问路由的角色权限
 * permissions: ['a:a:a', 'b:b:b']  // 访问路由的菜单权限
 * meta : {
    noCache: true                   // 如果设置为true，则不会被 <keep-alive> 缓存(默认 false)
    title: 'title'                  // 设置该路由在侧边栏和面包屑中展示的名字
    icon: 'svg-name'                // 设置该路由的图标，对应路径src/assets/icons/svg
    breadcrumb: false               // 如果设置为false，则不会在breadcrumb面包屑中显示
    activeMenu: '/system/user'      // 当路由设置了该属性，则会高亮相对应的侧边栏。
 }
 */

// 公共路由（/login 登录页为门户应用自持——登录页是应用功能而非包组件，0.0.9 起包不再内置；/redirect 由 @sh/ui-core 内置）
export const constantRoutes = [
  {
    // 登录页：门户自持，免登录直达（需同步加入 main.js whiteList，缺失会与 guard 的 SPA 内导航形成循环）
    path: '/login',
    component: () => import('@/views/login.vue'),
    hidden: true
  },
  {
    // 首页落地：登录回跳 /#/ 命中后进入 /index（dashboard 首页，静态兜底不依赖菜单数据修正）
    path: '/',
    component: Layout,
    redirect: '/index',
    hidden: true,
    children: [
      {
        path: 'index',
        component: () => import('@/views/dashboard/index.vue'),
        name: 'Home',
        meta: {title: '首页', icon: 'dashboard'}
      }
    ]
  },
  {
    path: '/register',
    component: () => import('@/views/register.vue'),
    hidden: true
  },
  {
    path: '/user',
    component: Layout,
    hidden: true,
    redirect: 'noredirect',
    children: [
      {
        path: 'profile/:activeTab?',
        component: () => import('@/views/user/profile/index'),
        name: 'Profile',
        meta: { title: '个人中心', icon: 'user' }
      }
    ]
  },
  {
    // 安全验证页：进入强制 MFA 应用前的二次验证（需登录态，不进白名单；未绑定强制引导绑定）
    path: '/security/verify',
    component: () => import('@/views/security/verify.vue'),
    name: 'SecurityVerify',
    hidden: true
  },
  {
    // 401/404 兜底页面组件统一由 @sh/ui-core 承载（components/error）
    path: '/:pathMatch(.*)*',
    component: () => import('@sh/ui-core/components/error/404.vue.js'),
    hidden: true
  },
  {
    path: '/401',
    component: () => import('@sh/ui-core/components/error/401.vue.js'),
    hidden: true
  }
]

// 动态路由 loadView 的组件池（import.meta.glob 必须在消费方求值；相对本文件 src/router/ 需上溯一级到 src/views/）
export const views = import.meta.glob('../views/**/*.vue')
