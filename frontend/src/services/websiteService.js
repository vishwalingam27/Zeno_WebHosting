import { api, unwrapData } from './api';

const websitePath = (id) => `/api/websites/${encodeURIComponent(id)}`;

/**
 * Website, deployment and upload API calls. Each method resolves with the
 * unwrapped `data` payload of the backend envelope.
 */
export const websiteService = {
  getDashboard: () => unwrapData(api.get('/api/dashboard')),

  listWebsites: ({ page = 0, size = 12, search, status, sort } = {}) => {
    const params = { page, size };
    if (search && search.trim()) params.search = search.trim();
    if (status && status !== 'ALL') params.status = status;
    if (sort) params.sort = sort;
    return unwrapData(api.get('/api/websites', { params }));
  },

  getWebsite: (id) => unwrapData(api.get(websitePath(id))),

  updateWebsite: (id, payload) => unwrapData(api.put(websitePath(id), payload)),

  deleteWebsite: (id) => api.delete(websitePath(id)).then(() => undefined),

  listDeployments: (id) => unwrapData(api.get(`${websitePath(id)}/deployments`)),

  getStatus: (id) => unwrapData(api.get(`${websitePath(id)}/status`)),

  /**
   * Uploads a ZIP archive. With `websiteId` a new version of that website is
   * deployed; otherwise a new website is created from the metadata fields.
   */
  uploadWebsite: ({ file, projectName, projectSlug, description, websiteId }, { onUploadProgress } = {}) => {
    const form = new FormData();
    form.append('file', file, file.name);
    if (websiteId != null) {
      form.append('websiteId', String(websiteId));
    } else {
      form.append('projectName', projectName ?? '');
      if (projectSlug && projectSlug.trim()) form.append('projectSlug', projectSlug.trim());
      if (description && description.trim()) form.append('description', description.trim());
    }
    return api
      .post('/api/websites/upload', form, { onUploadProgress })
      .then((response) => response?.data?.data);
  },
};
