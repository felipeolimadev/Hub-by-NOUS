# Changelog

Registro contínuo de alterações. Entradas novas devem indicar a branch exata e possuir ID único.

<!-- NOUS-CHANGELOG-ENTRIES -->
- [hybrid-changelog-v1] [main] **Melhorias:** O histórico de mudanças combina notas registradas pelos agentes e commits não documentados, organizado por categoria na release e no Updates.

- [hub-main-ds-policy-001] [main] **Melhorias:** Atualiza as instruções do consumidor para usar a main oficial do NOUS Design System e versões Maven imutáveis, preservando pins legados até migração deliberada e bloqueando builds cruzados automáticos.

- [nous-coordination-v1] [main] **Infraestrutura:** Adiciona protocolo privado de coordenacao, utilitario de reservas, testes e auditoria sem build Android; integra o link do Project #1 como painel.

- [nous-coordination-project-v1] [main] **Infraestrutura:** Integra o Project privado #1 à central de coordenação, com campos de produto/agente/branch/etapa/base/checkpoint e sincronização automática via CLI; mantém prioridade sob controle humano e reservas em Issues.

- [hub-governance-20261216] [main] **Melhorias:** Centraliza tarefas e torna o CI verificador de dependência imutável, com runner hosted por padrão e gate de migração preservado.

- [hub-ndk-portability-20261216] [main] **Correções:** Resolve o runtime C++ do NDK pelo host de compilação, sem alterar ABI, versão do NDK ou assinatura. Validação de build Linux permanece necessária.

- [hub-native-diagnostic-20261216] [main] **Melhorias:** Adiciona diagnóstico manual de compilação nativa Linux e verificação do runtime ARM64, sem gerar ou publicar APK.

- [coordination-public-20261216] [main] **Correções:** Atualiza a coordenação para aceitar a central pública autorizada, verificando repositório canônico, permissão de escrita e autoria dos registros; preserva reservas, checagens de conflitos e proteção de dados.

- [coordination-v2-20261216] [main] **Melhorias:** Introduz leases temporárias de 15 minutos por rodada, expiração calculada, liberação em checkpoints inativos, renovação verificada e transferência explícita; mantém histórico, TODO e proteção de HEAD.
