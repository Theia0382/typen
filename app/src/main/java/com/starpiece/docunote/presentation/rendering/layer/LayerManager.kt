package com.starpiece.docunote.presentation.rendering.layer

import android.util.Log

/**
 * 레이어 관리자
 *
 * 책임:
 * - 레이어 추가/제거/순서 변경
 * - Z-Order 정렬 관리
 * - 레이어 조회
 *
 * Phase 2: TextLayer, HandwritingLayer 관리
 * Phase 3+: ShapeLayer, ImageLayer, FormulaLayer 추가
 *
 * Clean Architecture 원칙:
 * - SRP: 레이어 생명주기 관리만 담당
 * - OCP: 새 레이어 추가 시 LayerManager 수정 불필요
 * - DIP: Layer 인터페이스에만 의존
 */
class LayerManager {
    /**
     * 레이어 리스트 (내부 관리)
     *
     * Z-Order 정렬 상태 유지
     */
    private val layers = mutableListOf<Layer>()

    /**
     * 레이어 추가
     *
     * @param layer 추가할 레이어
     * @throws IllegalArgumentException 동일한 ID의 레이어가 이미 존재하는 경우
     */
    fun addLayer(layer: Layer) {
        require(!hasLayer(layer.id)) {
            "Layer with id '${layer.id}' already exists"
        }

        layers.add(layer)
        sortLayersByZOrder()

        Log.d("LayerManager", "Added layer: ${layer.id}, zOrder=${layer.zOrder}")
    }

    /**
     * 레이어 제거
     *
     * @param layerId 제거할 레이어 ID
     * @return 제거 여부 (true: 제거됨, false: 존재하지 않음)
     */
    fun removeLayer(layerId: String): Boolean {
        val layer = layers.find { it.id == layerId } ?: return false

        layer.cleanup()
        layers.remove(layer)

        Log.d("LayerManager", "Removed layer: $layerId")
        return true
    }

    /**
     * 레이어 조회
     *
     * @param layerId 레이어 ID
     * @return 레이어 (존재하지 않으면 null)
     */
    fun getLayer(layerId: String): Layer? {
        return layers.find { it.id == layerId }
    }

    /**
     * 모든 레이어 조회 (Z-Order 정렬)
     *
     * @return 레이어 리스트 (Z-Order 오름차순)
     */
    fun getLayers(): List<Layer> {
        return layers.toList()  // 불변 리스트 반환
    }

    /**
     * 가시 레이어만 조회 (Z-Order 정렬)
     *
     * @return 가시 레이어 리스트 (Z-Order 오름차순)
     */
    fun getVisibleLayers(): List<Layer> {
        return layers.filter { it.isVisible }
    }

    /**
     * 레이어 가시성 변경
     *
     * @param layerId 레이어 ID
     * @param visible 가시성
     * @return 변경 여부 (true: 변경됨, false: 레이어 없음)
     */
    fun setLayerVisibility(layerId: String, visible: Boolean): Boolean {
        val layer = getLayer(layerId) ?: return false
        layer.isVisible = visible

        Log.d("LayerManager", "Set layer $layerId visibility to $visible")
        return true
    }

    /**
     * 모든 레이어 무효화
     *
     * 스크롤, 줌 등 전체 재렌더링 필요 시 호출
     */
    fun invalidateAll() {
        layers.forEach { it.invalidate() }
        Log.d("LayerManager", "Invalidated all layers")
    }

    /**
     * 특정 레이어 무효화
     *
     * @param layerId 레이어 ID
     * @return 무효화 여부 (true: 무효화됨, false: 레이어 없음)
     */
    fun invalidateLayer(layerId: String): Boolean {
        val layer = getLayer(layerId) ?: return false
        layer.invalidate()

        Log.d("LayerManager", "Invalidated layer: $layerId")
        return true
    }

    /**
     * 모든 레이어 정리
     *
     * 문서 닫기 또는 앱 종료 시 호출
     */
    fun cleanup() {
        layers.forEach { it.cleanup() }
        layers.clear()

        Log.d("LayerManager", "Cleaned up all layers")
    }

    /**
     * 레이어 존재 확인
     *
     * @param layerId 레이어 ID
     * @return 존재 여부
     */
    private fun hasLayer(layerId: String): Boolean {
        return layers.any { it.id == layerId }
    }

    /**
     * 레이어를 Z-Order 오름차순으로 정렬
     */
    private fun sortLayersByZOrder() {
        layers.sortBy { it.zOrder }
    }
}
