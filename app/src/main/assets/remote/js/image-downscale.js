/**
 * Canvas re-encode for attachments — long edge ≤1600px, JPEG quality stepped
 * down until the data URL fits under the phone's body limit. Shared by the
 * feedback form and the send-to-journal sheet so both accept the same pictures
 * the same way.
 *
 * @param {File|Blob} picked
 * @returns {Promise<string>} an `image/jpeg` data URL
 */
export const MAX_IMAGE_CHARS = 3_400_000; // comfortably under the phone's 4M-char body limit

export async function downscaleImage(picked) {
  const bitmap = await createImageBitmap(picked);
  try {
    const scaleTo = (limit) => {
      const longEdge = Math.max(bitmap.width, bitmap.height);
      const scale = Math.min(1, limit / longEdge);
      return { width: Math.max(1, Math.round(bitmap.width * scale)), height: Math.max(1, Math.round(bitmap.height * scale)) };
    };
    for (const [limit, quality] of [[1600, 0.82], [1600, 0.6], [1200, 0.72], [900, 0.66]]) {
      const { width, height } = scaleTo(limit);
      const canvas = document.createElement('canvas');
      canvas.width = width; canvas.height = height;
      canvas.getContext('2d').drawImage(bitmap, 0, 0, width, height);
      const url = canvas.toDataURL('image/jpeg', quality);
      if (url.length <= MAX_IMAGE_CHARS) return url;
    }
    throw new Error('That picture is too big even after resizing — crop it and try again.');
  } finally {
    bitmap.close?.();
  }
}
