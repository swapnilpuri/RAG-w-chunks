export const environment = {
  production: false,
  apiUrl: 'http://localhost:8081',
  /**
   * Optional value for the X-API-Key header (M1.4, HD-11a). Empty: no header is sent, which suits the dev
   * profile (protection disabled on a loopback listener). A key placed here is shipped to every browser and
   * is therefore a client identifier, not a secret: never commit a real key.
   */
  apiKey: ''
};
