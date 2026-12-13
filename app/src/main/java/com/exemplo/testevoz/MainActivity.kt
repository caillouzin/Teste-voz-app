    private fun reconhecerTextoDaImagem(uri: Uri) {
        try {
            val imagem = InputImage.fromFilePath(this, uri)
            Toast.makeText(this, "A ler texto da imagem...", Toast.LENGTH_SHORT).show()

            reconhecedorTexto.process(imagem)
                .addOnSuccessListener { visionText ->
                    val textoExtraido = visionText.text.trim()
                    if (textoExtraido.isEmpty()) {
                        Toast.makeText(
                            this,
                            "Nenhum texto encontrado na imagem",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        edtTexto.setText(textoExtraido)
                        traduzirParaPortugues(textoExtraido)
                    }
                }
                .addOnFailureListener { erro ->
                    Toast.makeText(
                        this,
                        "Erro no OCR: ${erro.localizedMessage ?: "falha ao ler imagem"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Não foi possível abrir a imagem: ${e.localizedMessage ?: "erro"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun traduzirParaPortugues(textoOriginal: String) {
        Toast.makeText(this, "A baixar/preparar tradutor...", Toast.LENGTH_SHORT).show()
        val condicoes = DownloadConditions.Builder()
            .build()

        tradutorEnPt.downloadModelIfNeeded(condicoes)
            .addOnSuccessListener {
                tradutorEnPt.translate(textoOriginal)
                    .addOnSuccessListener { textoTraduzido ->
                        edtTexto.setText(textoTraduzido)
                        Toast.makeText(this, "Texto traduzido!", Toast.LENGTH_SHORT).show()
                    }
                    .addOnFailureListener { erro ->
                        Toast.makeText(
                            this,
                            "Erro na tradução: ${erro.localizedMessage ?: "falha"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
            .addOnFailureListener { erro ->
                Toast.makeText(
                    this,
                    "Erro no modelo de idioma: ${erro.localizedMessage ?: "sem download"}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }
