export default {
  app: {
    title: 'セキュリティポリシー差異分析システム',
  },
  language: {
    switch: 'English',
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
