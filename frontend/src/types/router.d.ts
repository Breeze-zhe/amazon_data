import 'vue-router'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    /** 无需登录即可访问 */
    public?: boolean
    /** 访问该路由所需的权限点，与后端 @RequirePermission 一致 */
    permission?: string
  }
}