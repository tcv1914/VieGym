import { useEffect, useState } from 'react';
import { api, describeError } from '../api/client';
import { useModalBusy } from '../components/common';

type Role = 'THUMBNAIL' | 'GALLERY' | 'PRIMARY_VIDEO';
type Item = { mediaId: string; role: Role; sortOrder: number; accessUrl: string };
type Ticket = {
  mediaId: string;
  uploadUrl: string;
  requiredHeaders: Record<string, string>;
  constraints: { maxSizeBytes: number; allowedMimeTypes: string[] };
};

const base = '/api/v1/admin/media';
const labels = { THUMBNAIL: 'Ảnh đại diện', GALLERY: 'Ảnh bổ sung', PRIMARY_VIDEO: 'Video hướng dẫn' };

export function MediaPanel({ ownerId, ownerType }: { ownerId: string | null; ownerType: 'FOOD' | 'EXERCISE' }) {
  const [items, setItems] = useState<Item[]>([]);
  const [role, setRole] = useState<Role>('THUMBNAIL');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [pendingRemove, setPendingRemove] = useState<string | null>(null);
  useModalBusy(busy);
  const video = role === 'PRIMARY_VIDEO';
  const occupied = role !== 'GALLERY' && items.some(i => i.role === role);
  useEffect(() => {
    if (!ownerId) return;
    let current = true;
    setItems([]);
    setMessage('');
    api.get<{ items: Item[] }>(base + '?ownerType=' + ownerType + '&ownerId=' + ownerId)
      .then(data => { if (current) setItems(data.items); })
      .catch(error => { if (current) setMessage(describeError(error)); });
    return () => { current = false; };
  }, [ownerId, ownerType]);

  async function upload(file: File) {
    setBusy(true);
    setMessage('');
    let ticket: Ticket | undefined;
    let completing = false;
    try {
      const sortOrder = 1 + Math.max(0, ...items.filter(i => i.role === role).map(i => i.sortOrder));
      ticket = await api.post<Ticket>(base + '/upload-init', {
        ownerId, ownerType, role, sortOrder, mediaType: video ? 'VIDEO' : 'IMAGE',
        originalFileName: file.name, declaredMimeType: file.type, fileSizeBytes: file.size, visibility: 'PUBLIC',
      });
      const response = await fetch(ticket.uploadUrl, {
        method: 'PUT', headers: ticket.requiredHeaders, body: file, credentials: 'omit',
      });
      if (!response.ok) throw new Error('Không tải được tệp. Hãy chọn lại tệp.');
      completing = true;
      const saved = await api.post<Item>(base + '/' + ticket.mediaId + '/upload-complete', { fileSizeBytes: file.size });
      setItems(prev => [...prev, saved]);
    } catch (error) {
      if (ticket && !completing) await api.delete(base + '/' + ticket.mediaId).catch(() => {});
      setMessage(describeError(error));
    } finally {
      setBusy(false);
    }
  }

  async function remove(item: Item) {
    setPendingRemove(null);
    setBusy(true);
    setMessage('');
    try {
      await api.delete(base + '/' + item.mediaId);
      setItems(prev => prev.filter(i => i.mediaId !== item.mediaId));
    } catch (error) {
      setMessage(describeError(error));
    } finally {
      setBusy(false);
    }
  }

  if (!ownerId) return <p>Lưu bản nháp ở trạng thái ẩn, sau đó mở lại để thêm hình ảnh hoặc video.</p>;
  return <fieldset disabled={busy} style={{ border: '1px solid #ceded5', borderRadius: 12, padding: 16 }}>
    <legend>Minh họa</legend>
    {items.map(item => <div key={item.mediaId} style={{ display: 'flex', gap: 12, alignItems: 'center', marginBottom: 12 }}>
      {item.role === 'PRIMARY_VIDEO'
        ? <video controls preload="metadata" width="180" src={item.accessUrl} />
        : <img width="86" height="72" style={{ objectFit: 'cover', borderRadius: 8 }} src={item.accessUrl} alt={labels[item.role]} />}
      <span>{labels[item.role]} {item.sortOrder}</span>
      {pendingRemove === item.mediaId
        ? <span role="alert" style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
            <span>Gỡ tệp này khỏi danh mục? Việc gỡ có hiệu lực ngay, không cần bấm Lưu.</span>
            <button type="button" className="danger" autoFocus onClick={() => void remove(item)}>Gỡ tệp</button>
            <button type="button" onClick={() => setPendingRemove(null)}>Giữ lại</button>
          </span>
        : <button type="button" onClick={() => setPendingRemove(item.mediaId)}>Gỡ</button>}
    </div>)}
    <div className="grid-2">
      <select aria-label="Vị trí tệp" value={role} onChange={e => setRole(e.target.value as Role)}>
        <option value="THUMBNAIL">Ảnh đại diện</option>
        <option value="GALLERY">Ảnh bổ sung</option>
        {ownerType === 'EXERCISE' && <option value="PRIMARY_VIDEO">Video hướng dẫn</option>}
      </select>
      <input type="file" disabled={occupied} aria-label="Tải tệp minh họa"
        accept={video ? 'video/mp4,video/webm' : 'image/jpeg,image/png,image/webp'}
        onChange={e => {
          const file = e.target.files?.[0];
          e.target.value = '';
          if (file) void upload(file);
        }} />
    </div>
    <small>{occupied ? 'Gỡ tệp hiện tại để thay thế.' : 'Tệp được lưu ngay khi tải lên thành công.'}</small>
    {busy && <p role="status">Đang xử lý tệp…</p>}
    {message && <p role="alert">{message}</p>}
  </fieldset>;
}
