import { useEffect, useRef, useState } from 'react';
import { CheckCircle2, ImagePlus, LoaderCircle, RotateCcw, Trash2 } from 'lucide-react';
import { uploadImage, validateImage } from './image-upload';

export function ImageUploader({ entries, setEntries, linkCount, disabled }) {
  const [error, setError] = useState('');
  const requests = useRef(new Map());
  const previews = useRef(new Map());
  useEffect(() => () => {
    requests.current.forEach(controller => controller.abort());
    requests.current.clear();
    previews.current.forEach(url => URL.revokeObjectURL(url));
    previews.current.clear();
  }, []);
  useEffect(() => {
    const ids = new Set(entries.map(entry => entry.id));
    previews.current.forEach((url, id) => {
      if (!ids.has(id)) { URL.revokeObjectURL(url); previews.current.delete(id); }
    });
  }, [entries]);

  async function run(entry, controller) {
    try {
      const result = await uploadImage(entry.file, controller.signal);
      if (!controller.signal.aborted) setEntries(current => current.map(image => image.id === entry.id ? {...image, ...result, status: 'ready', error: ''} : image));
    } catch (err) {
      if (!controller.signal.aborted) setEntries(current => current.map(image => image.id === entry.id ? {...image, status: 'error', error: err.message} : image));
    } finally {
      if (requests.current.get(entry.id) === controller) requests.current.delete(entry.id);
    }
  }
  async function select(event) {
    const files = Array.from(event.target.files || []);
    event.target.value = '';
    if (!files.length) return;
    if (files.length + entries.length + linkCount > 20) { setError('Tổng số ảnh chọn và đường link không được vượt quá 20.'); return; }
    const invalid = files.find(file => validateImage(file));
    if (invalid) { setError(`${invalid.name}: ${validateImage(invalid)}`); return; }
    setError('');
    const added = files.map(file => {
      const id = crypto.randomUUID();
      const preview = URL.createObjectURL(file);
      previews.current.set(id, preview);
      requests.current.set(id, new AbortController());
      return {id, file, preview, name: file.name, status: 'uploading'};
    });
    setEntries(current => [...current, ...added]);
    // One request at a time per batch; each request contains exactly one file.
    for (const entry of added) {
      const controller = requests.current.get(entry.id);
      if (controller) await run(entry, controller);
    }
  }
  function remove(entry) {
    requests.current.get(entry.id)?.abort();
    requests.current.delete(entry.id);
    setEntries(current => current.filter(image => image.id !== entry.id));
  }
  function retry(entry) {
    if (requests.current.has(entry.id)) return;
    const controller = new AbortController();
    requests.current.set(entry.id, controller);
    setEntries(current => current.map(image => image.id === entry.id ? {...image, status: 'uploading', error: ''} : image));
    run(entry, controller);
  }
  return <div className="image-upload">
    <label className="upload-zone"><ImagePlus size={28}/><strong>Chọn ảnh từ máy</strong><span>JPG, PNG, WebP · Tối đa 5 MB mỗi ảnh</span>
      <input type="file" aria-label="Chọn ảnh từ máy" accept="image/jpeg,image/png,image/webp" multiple disabled={disabled || entries.length + linkCount >= 20} onChange={select}/>
    </label>
    <div className="upload-summary" aria-live="polite"><span>{entries.filter(image => image.status === 'ready').length} ảnh đã tải lên</span><span>{entries.length + linkCount}/20 ảnh</span></div>
    {error && <p className="upload-error" role="alert">{error}</p>}
    <div className="upload-list">{entries.map(entry => <article className="upload-entry" key={entry.id}>
      <img src={entry.preview} alt={`Xem trước ${entry.name}`}/>
      <div className="upload-info"><strong title={entry.name}>{entry.name}</strong>
        <span aria-live="polite">{entry.status === 'ready' ? <><CheckCircle2 size={14}/> Đã tải lên</> : entry.status === 'uploading' ? <><LoaderCircle className="spin" size={14}/> Đang tải / chờ tải…</> : 'Chưa tải được ảnh'}</span>
        {entry.error && <p className="upload-error" role="alert">{entry.error}</p>}
      </div>
      <div className="upload-actions">{entry.status === 'error' && <button type="button" className="icon-button" disabled={disabled} aria-label={`Thử lại ${entry.name}`} onClick={() => retry(entry)}><RotateCcw size={17}/></button>}
        <button type="button" className="icon-button" disabled={disabled} aria-label={`Bỏ ảnh ${entry.name}`} onClick={() => remove(entry)}><Trash2 size={17}/></button>
      </div>
    </article>)}</div>
    {entries.length > 0 && <p className="form-note">Bỏ ảnh chỉ gỡ khỏi vật phẩm này. Ảnh đã tải lên vẫn được lưu trên Cloudinary.</p>}
  </div>;
}
