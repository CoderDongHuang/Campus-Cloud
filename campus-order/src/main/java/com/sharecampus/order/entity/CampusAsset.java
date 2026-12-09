package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("campus_asset")
public class CampusAsset extends BaseEntity {
    private Long spaceId;
    private String assetCode;
    private String name;
    private String category;
    private Boolean publicFacility;
    private LocalDate warrantyUntil;
    private String status;
}
