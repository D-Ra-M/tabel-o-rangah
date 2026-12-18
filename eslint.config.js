const globals = require('globals');

const shared = {
  rules: {
    'no-undef': 'error',
    'no-unused-vars': ['warn', { args: 'none', caughtErrors: 'none' }],
    'no-unreachable': 'error',
    'no-dupe-keys': 'error',
    'no-multiple-empty-lines': ['warn', { max: 1, maxEOF: 0 }],
    'no-redeclare': 'error',
    'eqeqeq': ['warn', 'smart'],
    'no-eval': 'error',
    'no-implied-eval': 'error',
    'no-new-func': 'error'
  }
};

module.exports = [
  { ignores: ['node_modules/**', 'assets/vendor/**', 'test-results/**'] },
  {
    files: ['assets/js/**/*.js', 'android/**/*.js'],
    languageOptions: { ecmaVersion: 2022, sourceType: 'script', globals: { ...globals.browser, Sortable: 'readonly', TabelStorage: 'readonly', AndroidFiles: 'readonly', module: 'readonly' } },
    ...shared
  },
  {
    files: ['assets/service-worker.js'],
    languageOptions: { ecmaVersion: 2022, sourceType: 'script', globals: { ...globals.serviceworker } },
    ...shared
  },
  {
    files: ['tests/**/*.js', 'scripts/**/*.js', 'eslint.config.js'],
    languageOptions: { ecmaVersion: 2022, sourceType: 'commonjs', globals: { ...globals.node, ...globals.browser } },
    ...shared
  }
];
