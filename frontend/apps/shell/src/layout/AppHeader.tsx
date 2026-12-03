import { AppBar, Box, Button, Toolbar, Typography } from '@mui/material';
import { Link as RouterLink } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

export default function AppHeader() {
  const { user, isAdmin, logout } = useAuth();
  return (
    <AppBar position="static">
      <Toolbar sx={{ gap: 1 }}>
        <Button color="inherit" component={RouterLink} to="/">
          교육과정
        </Button>
        {user && (
          <Button color="inherit" component={RouterLink} to="/my/enrollments">
            내 신청 내역
          </Button>
        )}
        {isAdmin && (
          <Button color="inherit" component={RouterLink} to="/admin/courses">
            관리
          </Button>
        )}
        <Box sx={{ flexGrow: 1 }} />
        {user ? (
          <>
            <Typography sx={{ mr: 1 }}>{user.name}</Typography>
            <Button color="inherit" onClick={logout}>
              로그아웃
            </Button>
          </>
        ) : (
          <Button color="inherit" component={RouterLink} to="/login">
            로그인
          </Button>
        )}
      </Toolbar>
    </AppBar>
  );
}
