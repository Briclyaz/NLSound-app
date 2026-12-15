# DaxTune model

The `src` directory, including its tests, mirrors [DaxTune](https://github.com/pohorg43/daxtune/tree/c11ddd5bd4dc8dd0613d4efb06887e5e4fc5df0f/core/dax-model/src).

- Upstream commit `c11ddd5bd4dc8dd0613d4efb06887e5e4fc5df0f`
- Git tree for `core/dax-model/src` `8baa0ceb906edd26f76d86b40033bfeec0f17a92`

To update, apply the upstream diff for this directory, compare the resulting tree with DaxTune, and test the NLSound consumers before updating both hashes. The module build script and Android integration belong to NLSound.

On 2026-12-15, NLSound also adapted the Dolby tuner, charts and slider behavior from the same DaxTune revision under GPL-3.0. These changes live in `app/src/main/java/com/nlsound/app/ui` and use NLSound's themes, state holder and persistence layer. Review these adaptations separately when updating the model.
