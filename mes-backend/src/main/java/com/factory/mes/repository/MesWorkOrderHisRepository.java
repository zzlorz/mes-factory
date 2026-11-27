package com.factory.mes.repository;

import com.factory.mes.entity.MesWorkOrderHis;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesWorkOrderHisRepository extends JpaRepository<MesWorkOrderHis, Long> {
    List<MesWorkOrderHis> findByWorksheetIdOrderByIdDesc(Long worksheetId);
}
