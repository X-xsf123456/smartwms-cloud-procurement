import { computed, h, ref, shallowRef } from 'vue'
import { ElMessage, ElMessageBox, type TableInstance } from 'element-plus'
import { post, useSession, type Row } from './api'
import { display, forms, objects, orders } from './schema'

function identify(kind: string, row: Row) {
  if (orders.includes(kind)) return [row.order_no, row.warehouse]
  if (['logs', 'logins'].includes(kind))
    return ['#' + row.id, row.username, display('action', row.action), display('created_at', row.created_at)]
  if (row.product) return [row.order_no || row.code, row.product, row.warehouse, '#' + row.id]
  return [row.username || row.code, row.name]
}
const consequences: Record<string, string> = {
  inventory: '记录将暂停出入库和商城销售，实际库存数量不变。',
  transactions: '不会冲销库存，也不会改变历史统计。',
  alerts: '预警会从工作列表隐藏。库存再次跌破安全线时会重新提醒。',
  customer: '如有关联商城账号，账号将暂停登录。',
  product: '商品将从商城下架。',
  category: '分类下的商品将暂停在商城展示。',
  warehouse: '仓库将暂停出入库和商城配货。',
  users: '用户会立即退出登录，恢复后可重新登录。',
  roles: '使用该角色的用户将暂停登录。',
  permissions: '关联角色将暂停使用所选权限。',
}
export function useRemoval(currentKind: () => string, refresh: () => Promise<void>) {
  const s = useSession()
  const table = shallowRef<TableInstance>()
  const selection = ref<Row[]>([])
  const trash = ref(false)
  const working = ref(false)
  function blocked(row: Row) {
    if (trash.value) return ''
    const kind = currentKind()
    if (kind === 'users' && (row.id === s.user?.id || row.role_id === 1 || row.username === '@store'))
      return '当前用户、超级管理员和服务账号不可删除'
    if (kind === 'roles' && row.code === 'SUPER_ADMIN') return '超级管理员角色不可删除'
    if (kind === 'permissions' && ['system', 'read'].includes(row.code))
      return '系统管理和基础读取权限不可删除'
    if (kind === 'inventory' && Number(row.locked) > 0) return '请先处理锁定或预留库存'
    if (!orders.includes(kind)) return ''
    if (!['DRAFT', 'CANCELLED', 'COMPLETED', 'REJECTED'].includes(row.status)) return '请先完成或取消单据'
    if (row.store_id && row.status === 'COMPLETED' && !row.received_at) return '商城订单签收后可删除'
    return ''
  }
  function purgeBlocked(row: Row) {
    const kind = currentKind()
    if (kind === 'inventory' && (Number(row.qty) !== 0 || Number(row.locked) !== 0))
      return '库存量和锁定量均为零时才能彻底删除'
    if (kind === 'customer' && row.username) return '已绑定商城账号，不能彻底删除'
    if (kind === 'outbound' && row.store_id) return '需要保留客户订单，不能彻底删除'
    return ''
  }
  const purgeReason = computed(() => selection.value.map(purgeBlocked).find(Boolean) || '')
  const selectable = (row: Row) => !blocked(row)
  function clearSelection() {
    table.value?.clearSelection()
    selection.value = []
  }

  async function remove(row?: Row, purge = false) {
    if (working.value || (purge && !trash.value)) return
    const chosen = row ? [row] : [...selection.value]
    if (!chosen.length || chosen.some(purge ? purgeBlocked : blocked)) return
    const kind = currentKind()
    const isOrder = orders.includes(kind)
    const restore = trash.value && !purge
    const verb = purge ? '彻底删除' : restore ? '恢复' : '删除'
    const subject = chosen.length + (isOrder ? ' 张' : ' 条') + objects[kind]
    const irreversible = isOrder
      ? '将删除业务单据和明细，已提交的历史单据仅保留只读归档，不冲销库存。'
      : kind === 'transactions'
        ? '将删除流水明细，仅保留每日汇总，库存数量不变。'
        : kind === 'alerts'
          ? '关联处理记录也会删除。若库存仍低于安全线，系统会再次触发预警。'
          : kind === 'permissions'
            ? '将永久移除该权限及其全部角色授权。'
            : kind === 'users'
              ? '将永久删除员工账号、头像与关联授权。'
              : kind === 'logs' || kind === 'logins'
                ? '将永久移除所选日志。本次操作会留下新的审计记录。'
                : '仍被引用的记录将阻止整批删除。'
    const reason = purge
      ? '此操作无法撤销。' + irreversible
      : restore
        ? '所选记录将按原状态回到列表中。'
        : '将移入回收站，可随时恢复。' +
          (isOrder ? '库存、流水和历史统计保持不变。' : consequences[kind] || '')
    working.value = true
    try {
      const ok = await ElMessageBox.confirm(
        h('div', [
          h('p', reason),
          h(
            'ul',
            { class: 'removal-items' },
            chosen.map((x) => h('li', identify(kind, x).filter(Boolean).join(' · '))),
          ),
        ]),
        '确认' + verb + ' ' + subject + '？',
        {
          type: purge ? 'error' : restore ? 'info' : 'warning',
          confirmButtonText: '确认' + verb,
          confirmButtonClass: restore ? '' : 'el-button--danger',
          cancelButtonText: '取消',
          closeOnClickModal: false,
          autofocus: false,
        },
      ).then(
        () => true,
        () => false,
      )
      if (!ok) return
      const master = !!forms[kind] && !['users', 'roles'].includes(kind)
      const base = (isOrder ? '/orders/' : master ? '/master/' : '/recycle/') + kind
      const action = purge ? 'purge' : restore ? 'restore' : 'delete'
      await post(
        base + '/' + (row ? row.id : 'batch') + '/' + action,
        row ? undefined : { ids: chosen.map((x) => x.id) },
      )
      ElMessage.success(action === 'delete' ? subject + '已移入回收站' : '已' + verb + ' ' + subject)
      await refresh()
    } catch (e) {
      // The API interceptor already displays the server's reason for a rejected batch.
      if (!(e as { isAxiosError?: boolean })?.isAxiosError) throw e
    } finally {
      working.value = false
    }
  }
  return {
    table,
    selection,
    trash,
    working,
    blocked,
    purgeBlocked,
    purgeReason,
    selectable,
    clearSelection,
    remove,
  }
}
