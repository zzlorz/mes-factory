package com.factory.mes.repository;

import com.factory.mes.entity.MesToolingAsset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MesToolingAssetRepository extends JpaRepository<MesToolingAsset, Long> {
    Optional<MesToolingAsset> findByToolCode(String toolCode);
    List<MesToolingAsset> findAllByOrderByLineCodeAscStationCodeAscToolCodeAsc();
}
