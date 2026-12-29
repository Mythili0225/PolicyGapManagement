export default {
  app: {
    title: 'セキュリティポリシー差異分析システム',
  },
  language: {
    switch: 'English',
  },
  loading: '読み込み中…',
  role: {
    SECURITY_OFFICER: '情報セキュリティ担当者',
  },
  signIn: {
    title: 'ログイン',
    headline: '顧客別のセキュリティ要件と準拠状況を管理',
    summary: '配属変更に伴う端末の確認から是正、承認まで。',
    instruction: 'セキュリティ担当者のアカウントでログインしてください。',
    loginName: 'ログインID',
    loginNameRequired: 'ログインIDを入力してください。',
    password: 'パスワード',
    passwordRequired: 'パスワードを入力してください。',
    showPassword: 'パスワードを表示',
    hidePassword: 'パスワードを非表示',
    submit: 'ログイン',
    pending: 'ログイン中…',
  },
  signOut: 'ログアウト',
  dashboard: {
    title: 'ダッシュボード',
    signedInAs: 'ログイン中の担当者',
    underDevelopment: 'ダッシュボードは現在開発中です。',
  },
  // M01 to M11 are the message keys of the backend.
  failure: {
    M01: 'ログインに失敗したか、セッションが切れました。もう一度ログインしてください。',
    M02: 'この操作を行う権限がありません。ページを再読み込みして、もう一度お試しください。',
    M06: '入力内容を確認してください。',
    M11: 'サーバーで予期しないエラーが発生しました。しばらくしてから再度お試しください。解決しない場合は、エラーIDを管理者にお知らせください。',
    timeout: '時間内に応答がありませんでした。しばらくしてから再度お試しください。',
    unreachable: 'サーバーに接続できません。しばらくしてから再度お試しください。',
    unexpected: '予期しない応答を受信しました。しばらくしてから再度お試しください。',
    traceId: 'エラーID',
  },
  setup: {
    heading: '開発環境の確認',
    description: '業務画面の実装前に使用する一時的な初期化画面です。',
  },
  backend: {
    label: 'バックエンド接続',
    test: '接続を確認',
    checkedAt: '最終確認',
    state: {
      idle: '未確認',
      checking: '確認中…',
      up: '接続済み',
      unhealthy: '異常あり',
      failed: '接続できません',
    },
    detail: {
      up: 'バックエンドは正常に稼働しています（UP）。',
      unhealthy:
        'バックエンドは応答しましたが、正常に稼働していません。データベースの状態を確認してください。',
      timeout: '時間内に応答がありませんでした。しばらくしてから再度お試しください。',
      unreachable:
        'バックエンドに接続できません。ポート8081で起動していることを確認し、再度お試しください。',
      unexpected: '想定外の応答を受信しました。バックエンドの設定を確認してください。',
    },
  },
}
