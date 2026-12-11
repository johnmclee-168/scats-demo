// CloudFront Function (viewer request): single-page-app routing. Paths without a file extension
// (for example /callback) are served index.html; /api/* never reaches this function's rewrite.
function handler(event) {
  var request = event.request;
  var uri = request.uri;
  if (uri.indexOf('/api/') === 0) {
    return request;
  }
  if (uri === '/' || uri.lastIndexOf('.') < uri.lastIndexOf('/')) {
    request.uri = '/index.html';
  }
  return request;
}
