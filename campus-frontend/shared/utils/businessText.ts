export function maskIdentifier(value: string | number | null | undefined) {
  const identifier = String(value ?? '')
  if (!identifier) return ''
  return '****' + (identifier.length > 4 ? identifier.slice(-4) : '')
}

export function formatBusinessText(value: string | null | undefined) {
  return String(value ?? '')
    .replace(/\b(workerId|studentId|userId|personNo|workerNo|studentNo)\s*[=:：]\s*(\d+)\b/gi, (_, field: string, identifier: string) => {
      const labels: Record<string, string> = {
        workerid: '工号', workerno: '工号', studentid: '学号', studentno: '学号', userid: '用户编号', personno: '学号',
      }
      return (labels[field.toLowerCase()] || '工号') + '=' + maskIdentifier(identifier)
    })
    .replace(/(工号|学号|用户编号)\s*[=:：]\s*(\d+)\b/g, (_, label: string, identifier: string) => label + '=' + maskIdentifier(identifier))
}
