import { request, ApiError } from './api.js';
import { imageUrl } from './lib.js';

export function validateImage(file) {
  if (!file || !file.size) return 'Ảnh đang trống. Vui lòng chọn file khác.';
  if (file.size > 5 * 1024 * 1024) return 'Ảnh không được lớn hơn 5 MB.';
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) return 'Chỉ chọn ảnh JPG, PNG hoặc WebP.';
  return '';
}

export async function uploadImage(file, signal) {
  const invalid = validateImage(file);
  if (invalid) throw new Error(invalid);
  const body = new FormData();
  body.append('file', file);
  let result;
  try {
    result = await request('/admin/uploads/images', { method: 'POST', body, signal });
  } catch (error) {
    if (error.status === 503) throw new ApiError('Dịch vụ ảnh chưa được cấu hình. Vui lòng liên hệ quản trị viên.', 503);
    if (error.status === 502) throw new ApiError('Dịch vụ ảnh chưa nhận được file. Vui lòng thử lại.', 502);
    if (error.status === 413) throw new ApiError('Ảnh vượt dung lượng cho phép (5 MB).', 413);
    throw error;
  }
  if (!imageUrl(result?.url) || !result.url.startsWith('https://') || !result.publicId) {
    throw new Error('Máy chủ chưa trả về đường dẫn ảnh hợp lệ. Vui lòng thử lại.');
  }
  return result;
}

export function itemImageUrls(links, uploads) {
  if (uploads.some(image => image.status !== 'ready')) throw new Error('Chờ tải ảnh xong; hãy thử lại hoặc bỏ ảnh bị lỗi trước khi tạo vật phẩm.');
  const urls = [...uploads.map(image => image.url), ...links.map(link => link.trim()).filter(Boolean)];
  if (urls.length > 20) throw new Error('Mỗi vật phẩm có tối đa 20 ảnh.');
  if (urls.some(url => !imageUrl(url))) throw new Error('Ảnh cần là đường dẫn HTTP hoặc HTTPS hợp lệ.');
  return urls;
}
