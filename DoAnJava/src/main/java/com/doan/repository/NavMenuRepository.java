package com.doan.repository;

import com.doan.entity.NavMenu;
import com.doan.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface NavMenuRepository extends JpaRepository<NavMenu, Long> {
    List<NavMenu> findByRoleAndActiveTrueOrderBySortOrderAsc(User.Role role);
    List<NavMenu> findAllByOrderByRoleAscSortOrderAsc();
}
