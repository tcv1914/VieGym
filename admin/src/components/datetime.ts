/** Mọi thời điểm hiển thị theo giờ Việt Nam, không phụ thuộc múi giờ của máy admin. */
export const VN_TZ = 'Asia/Ho_Chi_Minh';

export function formatDate(iso: string | Date): string {
  return new Date(iso).toLocaleDateString('vi-VN', { timeZone: VN_TZ });
}

export function formatDateTime(iso: string | Date): string {
  return new Date(iso).toLocaleString('vi-VN', { timeZone: VN_TZ });
}

export function formatToday(): string {
  return new Date().toLocaleDateString('vi-VN', {
    timeZone: VN_TZ,
    weekday: 'long',
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
  });
}

/** yyyy-mm-dd (ô chọn ngày) → ISO instant theo giờ Việt Nam (+07:00); đầu ngày cho "từ", cuối ngày cho "đến". */
export function dayToInstant(value: string, endOfDay: boolean): string | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return null;
  const d = new Date(`${value}T${endOfDay ? '23:59:59.999' : '00:00:00.000'}+07:00`);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}
