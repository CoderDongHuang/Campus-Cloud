package com.sharecampus.product.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.core.exception.*;
import com.sharecampus.common.mq.*;
import com.sharecampus.product.entity.*;
import com.sharecampus.product.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class ReservationService {
    private final ProductSkuMapper skuMapper;
    private final ProductSpuMapper spuMapper;
    private final ServiceReservationMapper reservationMapper;
    @Value("${campus.booking.slot-capacity:5}") private int slotCapacity = 5;

    @Transactional
    public ServiceReservation reserve(String orderNo, Long skuId, LocalDateTime appointment) {
        if (orderNo == null || appointment == null || !appointment.isAfter(LocalDateTime.now())
                || appointment.isAfter(LocalDateTime.now().plusDays(30))) throw new BizException(ErrorCode.PARAM_ERROR);
        // All reservations for a SKU serialize on this row, including slot-capacity checks.
        ProductSku sku = skuMapper.selectOne(new LambdaQueryWrapper<ProductSku>().eq(ProductSku::getId, skuId).last("FOR UPDATE"));
        if (sku == null) throw new BizException(ErrorCode.NOT_FOUND);
        ServiceReservation existing = reservationMapper.selectOne(new LambdaQueryWrapper<ServiceReservation>()
                .eq(ServiceReservation::getOrderNo, orderNo));
        if (existing != null) {
            if (!skuId.equals(existing.getSkuId()) || "RELEASED".equals(existing.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
            return existing;
        }
        ProductSpu spu = spuMapper.selectById(sku.getSpuId());
        if (spu == null || !Integer.valueOf(1).equals(spu.getStatus()) || sku.getStock() == null || sku.getStock() <= 0) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        LocalDateTime slot = appointment.truncatedTo(ChronoUnit.HOURS);
        Long count = reservationMapper.selectCount(new LambdaQueryWrapper<ServiceReservation>()
                .eq(ServiceReservation::getSkuId, skuId).eq(ServiceReservation::getSlotTime, slot)
                .in(ServiceReservation::getStatus, "HELD", "CONFIRMED"));
        if (count >= slotCapacity) throw new BizException(ErrorCode.RATE_LIMIT.getCode(), "该服务时段已约满");
        sku.setStock(sku.getStock() - 1);
        skuMapper.updateById(sku);
        ServiceReservation reservation = new ServiceReservation();
        reservation.setOrderNo(orderNo);
        reservation.setSkuId(skuId);
        reservation.setUnitPrice(sku.getPrice());
        reservation.setSlotTime(slot);
        reservation.setStatus("HELD");
        reservationMapper.insert(reservation);
        return reservation;
    }

    @Transactional
    public void release(String orderNo) { change(orderNo, false); }

    private void change(String orderNo, boolean paid) {
        ServiceReservation existing = reservationMapper.selectOne(new LambdaQueryWrapper<ServiceReservation>()
                .eq(ServiceReservation::getOrderNo, orderNo));
        if (existing == null) return;
        ProductSku sku = skuMapper.selectOne(new LambdaQueryWrapper<ProductSku>()
                .eq(ProductSku::getId, existing.getSkuId()).last("FOR UPDATE"));
        ServiceReservation reservation = reservationMapper.selectOne(new LambdaQueryWrapper<ServiceReservation>()
                .eq(ServiceReservation::getOrderNo, orderNo).last("FOR UPDATE"));
        if ("RELEASED".equals(reservation.getStatus())) return;
        if (paid) {
            if (!"HELD".equals(reservation.getStatus())) return;
            reservation.setStatus("CONFIRMED");
        } else {
            sku.setStock(sku.getStock() + 1);
            skuMapper.updateById(sku);
            reservation.setStatus("RELEASED");
        }
        reservationMapper.updateById(reservation);
    }

    @Transactional
    @RabbitListener(queues = "order.product.resources.queue")
    public void onOrder(MqMessage message) {
        message.withTenant(() -> change(message.getData(), "order.resource.paid".equals(message.getType())));
    }
}
