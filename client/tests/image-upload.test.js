import test from 'node:test';
import assert from 'node:assert/strict';
import { validateImage, uploadImage, itemImageUrls } from '../src/image-upload.js';

test('rejects empty, unsupported and oversized files; accepts boundary size', () => {
  assert.ok(validateImage({size:0,type:'image/png'}));
  assert.ok(validateImage({size:1,type:'text/plain'}));
  assert.ok(validateImage({size:5*1024*1024+1,type:'image/png'}));
  assert.equal(validateImage({size:5*1024*1024,type:'image/png'}),'');
});
test('item submission never includes failed/pending images or exceeds 20', () => {
  assert.throws(()=>itemImageUrls([],[{status:'uploading'}]));
  assert.throws(()=>itemImageUrls([],[{status:'error'}]));
  assert.throws(()=>itemImageUrls(Array(21).fill('https://example.com/a'),[]));
  assert.deepEqual(itemImageUrls([' https://example.com/b '],[{status:'ready',url:'https://example.com/a'}]),['https://example.com/a','https://example.com/b']);
});
test('upload sends authenticated multipart, preserves abort signal and validates response', async () => {
  const originalFetch=globalThis.fetch, originalStorage=globalThis.sessionStorage;
  globalThis.sessionStorage={getItem:()=> 'test-token'};
  const file=new File(['sample'],'test.png',{type:'image/png'});
  const signal=new AbortController().signal;
  try {
    globalThis.fetch=async (path,options)=>{
      assert.equal(path,'/api/admin/uploads/images');
      assert.equal(options.method,'POST');
      assert.equal(options.headers.Authorization,'Bearer test-token');
      assert.equal(options.headers['Content-Type'],undefined);
      assert.equal(options.signal,signal);
      assert.ok(options.body instanceof FormData);
      assert.equal(options.body.get('file').name,'test.png');
      return Response.json({url:'https://example.com/image.png',publicId:'items/test'});
    };
    assert.equal((await uploadImage(file,signal)).publicId,'items/test');
    globalThis.fetch=async()=>Response.json({});
    await assert.rejects(uploadImage(file),/đường dẫn ảnh/);
    for (const status of [413,502,503]) {
      globalThis.fetch=async()=>new Response('error',{status});
      await assert.rejects(uploadImage(file),error=>error.status===status);
    }
  } finally {globalThis.fetch=originalFetch;globalThis.sessionStorage=originalStorage;}
});
