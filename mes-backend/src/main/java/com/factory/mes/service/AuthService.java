package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.entity.SysRole;
import com.factory.mes.entity.SysUser;
import com.factory.mes.entity.SysUserRole;
import com.factory.mes.repository.SysRoleRepository;
import com.factory.mes.repository.SysUserRepository;
import com.factory.mes.repository.SysUserRoleRepository;
import com.factory.mes.security.AuthException;
import com.factory.mes.security.AuthPrincipal;
import com.factory.mes.security.JwtUtil;
import com.factory.mes.security.PasswordUtil;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private final SysUserRepository userRepo;
    private final SysRoleRepository roleRepo;
    private final SysUserRoleRepository userRoleRepo;
    private final JwtUtil jwtUtil;
    private final AuditService auditService;

    public AuthService(
            SysUserRepository userRepo,
            SysRoleRepository roleRepo,
            SysUserRoleRepository userRoleRepo,
            JwtUtil jwtUtil,
            AuditService auditService) {
        this.userRepo = userRepo;
        this.roleRepo = roleRepo;
        this.userRoleRepo = userRoleRepo;
        this.jwtUtil = jwtUtil;
        this.auditService = auditService;
    }

    public Map<String, Object> loginByPassword(String empNo, String rawPassword) {
        if (empNo == null || empNo.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            throw new MesBizException("AUTH_EMPTY", "请输入工号和密码");
        }
        SysUser user = userRepo.findByEmpNo(empNo.trim())
                .orElseThrow(() -> {
                    auditService.recordAuth(empNo.trim(), empNo.trim(), "UNKNOWN", "USER_JWT",
                            "账号密码登录", "FAILED", "工号不存在");
                    return new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "工号或密码错误");
                });

        if (!Boolean.TRUE.equals(user.getEnabled())) {
            auditService.recordAuth(user.getEmpNo(), user.getDisplayName(), "", "USER_JWT",
                    "账号密码登录", "DENIED", "账号已被停用");
            throw new AuthException(HttpStatus.UNAUTHORIZED, "USER_DISABLED", "账号已停用，请联系管理员");
        }

        if (!PasswordUtil.verify(rawPassword, user.getPasswordHash())) {
            auditService.recordAuth(user.getEmpNo(), user.getDisplayName(), "", "USER_JWT",
                    "账号密码登录", "FAILED", "密码校验不匹配");
            throw new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "工号或密码错误");
        }

        return issueSession(user, "USER_JWT", "账号密码登录");
    }

    public Map<String, Object> loginByBadge(String badgeCode) {
        if (badgeCode == null || badgeCode.isBlank()) {
            throw new MesBizException("BADGE_EMPTY", "请扫描或选择有效工牌卡号");
        }
        SysUser user = userRepo.findByBadgeCode(badgeCode.trim())
                .orElseThrow(() -> {
                    auditService.recordAuth(badgeCode.trim(), "未绑定工牌", "UNKNOWN", "BADGE_SWIPE",
                            "RFID刷卡登录", "FAILED", "无效工牌卡号: " + badgeCode);
                    return new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_BADGE", "未识别的工牌卡号: " + badgeCode);
                });

        if (!Boolean.TRUE.equals(user.getEnabled())) {
            auditService.recordAuth(user.getEmpNo(), user.getDisplayName(), "", "BADGE_SWIPE",
                    "RFID刷卡登录", "DENIED", "账号已被停用");
            throw new AuthException(HttpStatus.UNAUTHORIZED, "USER_DISABLED", "该工牌所属账号已停用");
        }

        return issueSession(user, "BADGE_SWIPE", "RFID工牌刷卡上岗");
    }

    private Map<String, Object> issueSession(SysUser user, String channel, String actionLabel) {
        user.setLastLoginAt(LocalDateTime.now());
        userRepo.save(user);

        UserProfileView profile = buildProfile(user);
        String token = jwtUtil.createToken(user.getEmpNo(), channel);

        auditService.recordAuth(
                user.getEmpNo(),
                user.getDisplayName(),
                String.join(",", profile.roles()),
                channel,
                actionLabel,
                "SUCCESS",
                "登录成功，产线数据域: " + user.getLineScope()
        );

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("token", token);
        res.put("authChannel", channel);
        res.put("user", profile);
        return res;
    }

    public List<Map<String, Object>> listDemoAccounts() {
        List<SysUser> users = userRepo.findAllByOrderByIdAsc();
        List<Map<String, Object>> list = new ArrayList<>();
        for (SysUser u : users) {
            if (!Boolean.TRUE.equals(u.getEnabled())) continue;
            UserProfileView p = buildProfile(u);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("empNo", u.getEmpNo());
            item.put("displayName", u.getDisplayName());
            item.put("badgeCode", u.getBadgeCode());
            item.put("lineScope", u.getLineScope());
            item.put("roles", p.roles());
            item.put("roleNames", p.roleNames());
            list.add(item);
        }
        return list;
    }

    public List<Map<String, Object>> listAllUsers() {
        return userRepo.findAllByOrderByIdAsc().stream().map(u -> {
            UserProfileView p = buildProfile(u);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", u.getId());
            row.put("empNo", u.getEmpNo());
            row.put("displayName", u.getDisplayName());
            row.put("badgeCode", u.getBadgeCode());
            row.put("lineScope", u.getLineScope());
            row.put("enabled", u.getEnabled());
            row.put("lastLoginAt", u.getLastLoginAt());
            row.put("createdAt", u.getCreatedAt());
            row.put("roles", p.roles());
            row.put("roleNames", p.roleNames());
            row.put("permissions", p.permissions());
            return row;
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveUser(
            Long id,
            String empNo,
            String displayName,
            String password,
            String badgeCode,
            String lineScope,
            List<String> roleCodes) {
        if (empNo == null || empNo.isBlank() || displayName == null || displayName.isBlank()) {
            throw new MesBizException("INVALID_USER", "工号和姓名不能为空");
        }
        String normalizedEmp = empNo.trim();
        String normalizedBadge = (badgeCode != null && !badgeCode.isBlank()) ? badgeCode.trim() : null;
        String scope = (lineScope != null && !lineScope.isBlank()) ? lineScope.trim() : "ALL";

        SysUser user;
        boolean isCreate = (id == null);
        if (isCreate) {
            if (userRepo.findByEmpNo(normalizedEmp).isPresent()) {
                throw new MesBizException("EMP_EXISTS", "工号已存在: " + normalizedEmp);
            }
            if (normalizedBadge != null && userRepo.findByBadgeCode(normalizedBadge).isPresent()) {
                throw new MesBizException("BADGE_EXISTS", "工牌卡号已被绑定: " + normalizedBadge);
            }
            user = new SysUser();
            user.setEmpNo(normalizedEmp);
            String pwd = (password != null && !password.isBlank()) ? password : "123456";
            user.setPasswordHash(PasswordUtil.hash(pwd));
            user.setEnabled(true);
        } else {
            user = userRepo.findById(id)
                    .orElseThrow(() -> new MesBizException("USER_NOT_FOUND", "用户不存在"));
            if (normalizedBadge != null) {
                userRepo.findByBadgeCode(normalizedBadge).ifPresent(other -> {
                    if (!other.getId().equals(id)) {
                        throw new MesBizException("BADGE_EXISTS", "工牌卡号已被其他员工绑定: " + normalizedBadge);
                    }
                });
            }
            if (password != null && !password.isBlank()) {
                user.setPasswordHash(PasswordUtil.hash(password));
            }
        }

        user.setDisplayName(displayName.trim());
        user.setBadgeCode(normalizedBadge);
        user.setLineScope(scope);
        SysUser saved = userRepo.save(user);

        // 重置关联角色
        userRoleRepo.deleteByUserId(saved.getId());
        List<String> codes = (roleCodes == null || roleCodes.isEmpty()) ? List.of("OPERATOR") : roleCodes;
        for (String rc : codes) {
            SysRole role = roleRepo.findByRoleCode(rc.trim())
                    .orElseThrow(() -> new MesBizException("ROLE_NOT_FOUND", "角色不存在: " + rc));
            SysUserRole link = new SysUserRole();
            link.setUserId(saved.getId());
            link.setRoleId(role.getId());
            userRoleRepo.save(link);
        }

        auditService.record(
                "用户与权限",
                isCreate ? "新增人员与授权" : "变更人员权限/产线域",
                saved.getEmpNo(),
                "姓名=" + saved.getDisplayName() + ", 角色=" + String.join(",", codes) + ", 数据域=" + scope
        );

        UserProfileView profile = buildProfile(saved);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", saved.getId());
        out.put("empNo", saved.getEmpNo());
        out.put("displayName", saved.getDisplayName());
        out.put("badgeCode", saved.getBadgeCode());
        out.put("lineScope", saved.getLineScope());
        out.put("enabled", saved.getEnabled());
        out.put("roles", profile.roles());
        out.put("roleNames", profile.roleNames());
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public SysUser toggleUserStatus(Long id, boolean enabled) {
        SysUser user = userRepo.findById(id)
                .orElseThrow(() -> new MesBizException("USER_NOT_FOUND", "用户不存在"));
        if ("admin".equalsIgnoreCase(user.getEmpNo()) && !enabled) {
            throw new MesBizException("CANNOT_DISABLE_ADMIN", "系统内置超级管理员 admin 不允许停用");
        }
        user.setEnabled(enabled);
        SysUser saved = userRepo.save(user);
        auditService.record("用户与权限", enabled ? "启用账号" : "停用账号", saved.getEmpNo(),
                "账号 [" + saved.getDisplayName() + "] 状态变更为 " + (enabled ? "ENABLED" : "DISABLED"));
        return saved;
    }

    public List<SysRole> listAllRoles() {
        return roleRepo.findAllByOrderByIdAsc();
    }

    @Transactional(rollbackFor = Exception.class)
    public SysRole updateRolePermissions(Long roleId, List<String> permissions) {
        SysRole role = roleRepo.findById(roleId)
                .orElseThrow(() -> new MesBizException("ROLE_NOT_FOUND", "角色不存在"));
        if ("ADMIN".equals(role.getRoleCode())) {
            throw new MesBizException("ADMIN_READONLY", "内置超级管理员角色权限不可裁剪");
        }
        String joined = permissions == null ? "" : permissions.stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.joining(","));
        role.setPermissions(joined);
        SysRole saved = roleRepo.save(role);
        auditService.record("用户与权限", "调整角色权限矩阵", saved.getRoleCode(),
                "更新角色 [" + saved.getRoleName() + "] 权限点数量=" + (permissions == null ? 0 : permissions.size()));
        return saved;
    }

    public UserProfileView buildProfile(SysUser user) {
        List<SysUserRole> links = userRoleRepo.findByUserId(user.getId());
        Set<Long> rIds = links.stream().map(SysUserRole::getRoleId).collect(Collectors.toSet());
        List<SysRole> roles = rIds.isEmpty() ? List.of() : roleRepo.findAllById(rIds);

        List<String> roleCodes = roles.stream().map(SysRole::getRoleCode).toList();
        List<String> roleNames = roles.stream().map(SysRole::getRoleName).toList();
        Set<String> permSet = new LinkedHashSet<>();
        for (SysRole r : roles) {
            if (r.getPermissions() != null) {
                Arrays.stream(r.getPermissions().split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .forEach(permSet::add);
            }
        }
        return new UserProfileView(
                user.getId(),
                user.getEmpNo(),
                user.getDisplayName(),
                user.getBadgeCode(),
                user.getLineScope(),
                roleCodes,
                roleNames,
                new ArrayList<>(permSet)
        );
    }

    public Map<String, Object> profileFromPrincipal(AuthPrincipal p) {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("id", p.userId());
        res.put("empNo", p.empNo());
        res.put("displayName", p.displayName());
        res.put("lineScope", p.lineScope());
        res.put("authChannel", p.authChannel());
        res.put("roles", p.roles());
        res.put("permissions", p.permissions());
        return res;
    }

    public record UserProfileView(
            Long id,
            String empNo,
            String displayName,
            String badgeCode,
            String lineScope,
            List<String> roles,
            List<String> roleNames,
            List<String> permissions
    ) {}
}
